package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.AiUsageLogEntity
import com.aistudymentor.data.local.entity.AppSettingEntity
import com.aistudymentor.data.remote.integration.ai.AiGateway
import com.aistudymentor.data.remote.integration.ai.AiProviderHealth
import com.aistudymentor.data.remote.integration.ai.AttachmentContentExtractor
import com.aistudymentor.data.remote.integration.ai.DeepSeekProvider
import com.aistudymentor.data.remote.integration.ai.ImageGenClient
import com.aistudymentor.data.remote.integration.ai.OnDeviceOcr
import com.aistudymentor.data.remote.integration.ai.OnDeviceTranslator
import com.aistudymentor.data.remote.integration.ai.OpenAiProvider
import com.aistudymentor.data.remote.integration.ai.PdfRasterizer
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.DateUtils
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import com.aistudymentor.fakedata.FakeDataSeeder
import com.aistudymentor.data.remote.dto.progress.InsightDto
import com.aistudymentor.usecase.progress.GetInsightsUseCase
import com.aistudymentor.usecase.progress.ProgressPeriod
import com.aistudymentor.usecase.progress.ProgressInsight
import com.aistudymentor.usecase.progress.ProgressSummary
import java.lang.reflect.Proxy
import java.time.Clock
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Kiểm tra guard thật của B bằng Room; mọi case dừng trước bước provider nên không gọi mạng. */
class ProgressInsightQuotaTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: AiRepositoryImpl
    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val client = OkHttpClient()
        val pdf = PdfRasterizer(context)
        val openAi = OpenAiProvider(client, AppJson, pdf)
        val ocr = OnDeviceOcr()
        repository = AiRepositoryImpl(
            db, AiGateway(DeepSeekProvider(openAi), openAi, AiProviderHealth(context)),
            db.aiUsageDao(), db.profileDao(), db.conversationDao(), ocr, pdf,
            AttachmentContentExtractor(context, ocr, pdf), OnDeviceTranslator(), ImageGenClient(),
            db.outboxDao(), ConfigRepositoryImpl(db.configDao()), SyncScheduler(context), AppJson
        )
    }
    @After fun tearDown() { db.close() }

    @Test fun insightUsesSharedTextQuotaAndDoesNotCallProviderWhenExhausted(): Unit = runBlocking {
        db.configDao().upsertAll(listOf(AppSettingEntity(AppConstants.ConfigKey.QUOTA_CHAT_PER_DAY, "2", 0)))
        log("chat", "success")
        log("insight", "success")
        val result = repository.insight("{\"total_user_questions\":5}")
        assertEquals("QUOTA_EXCEEDED", (result as AppResult.Error).code)
        assertEquals(2 to 2, repository.getChatQuotaStatus())
        assertEquals(0, db.outboxDao().countPending())
    }

    @Test fun emptyOrBlockedInsightInputIsRejectedBeforeAnyAiCall(): Unit = runBlocking {
        assertEquals("VALIDATION_ERROR", (repository.insight(" ") as AppResult.Error).code)
        assertEquals("VALIDATION_ERROR", (repository.insight("hack") as AppResult.Error).code)
        assertEquals(0, db.aiUsageDao().countSince(listOf("insight"), 0))
        assertEquals(0, db.outboxDao().countPending())
    }

    @Test fun textQuotaIgnoresFailedCallsOtherFeaturesAndPreviousVnDay(): Unit = runBlocking {
        db.configDao().upsertAll(listOf(AppSettingEntity(AppConstants.ConfigKey.QUOTA_CHAT_PER_DAY, "2", 0)))
        log("chat", "success")
        log("insight", "error")
        log("game", "success")
        log("insight", "success", DateUtils.startOfTodayMillis() - 1)
        assertEquals(1 to 2, repository.getChatQuotaStatus())
    }

    @Test fun insightsReadActualRoomStatsWithoutChangingXpOrSampleData(): Unit = runBlocking {
        FakeDataSeeder(db).seedIfEmpty()
        val stats = ProgressRepositoryImpl(db, progressFiles(db)).observeSummary().first()
        val profile = db.profileDao().get()
        val ledger = db.gamificationDao().sumXp()
        val outbox = db.outboxDao().countPending()
        var input = ""
        val fakeAi = Proxy.newProxyInstance(IAiRepository::class.java.classLoader,
            arrayOf(IAiRepository::class.java)) { _, method, args ->
            check(method.name == "insight") { "Chỉ được gọi insight" }
            input = args!![0] as String
            AppResult.Success(InsightDto("Nhận xét từ số liệu Room"))
        } as IAiRepository
        val report = (GetInsightsUseCase(ProgressRepositoryImpl(db, progressFiles(db)), fakeAi, Clock.systemUTC()) { true }
            (ProgressPeriod.ALL) as AppResult.Success).data
        assertEquals(13L, stats.totalQuestions)
        assertEquals(7L, stats.completedAttempts)
        assertTrue(input.contains("\"total_user_questions_including_pending_or_failed\":13"))
        assertTrue(input.contains("\"retake_quiz_duration_millis\":1080000"))
        assertEquals(ProgressInsight.fingerprint(ProgressSummary(ProgressPeriod.ALL, report.window, stats)),
            report.statisticsFingerprint)
        assertEquals(profile, db.profileDao().get())
        assertEquals(ledger, db.gamificationDao().sumXp())
        assertEquals(outbox, db.outboxDao().countPending())
    }

    private suspend fun log(feature: String, status: String, now: Long = System.currentTimeMillis()) {
        db.aiUsageDao().insert(AiUsageLogEntity(feature = feature, status = status,
            provider = "test", model = "no-network", createdAt = now))
    }
}
