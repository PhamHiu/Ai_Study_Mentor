package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.BuildConfig
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.data.remote.integration.ai.*
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.usecase.progress.*
import com.aistudymentor.utils.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import org.junit.Assert.*
import org.junit.Test
import java.time.Clock
import java.util.concurrent.TimeUnit

/** Opt-in: chỉ số tổng hợp tự tạo + Room riêng; không đọc DB chính hay in khóa/nội dung phản hồi. */
class ProgressInsightLiveTest {
    @Test fun syntheticStatisticsThroughRealGatewayAreLoggedAndCached(): Unit = runBlocking {
        assumeTrue("Chỉ chạy riêng khi f32_live=true",
            InstrumentationRegistry.getArguments().getString("f32_live") == "true")
        assertEquals("Chạy bản riêng bằng -Pf32Verification=true, không dùng app chính.",
            "com.aistudymentor.f32check", BuildConfig.APPLICATION_ID)
        assertTrue("F32_CONFIG_MISSING: chưa có cấu hình AI debug; không coi là live test đã đạt.",
            BuildConfig.DEEPSEEK_KEY_MAIN.isNotBlank() || BuildConfig.DEEPSEEK_KEY_CONTENT.isNotBlank() ||
                BuildConfig.OPENAI_API_KEY.isNotBlank())
        println("F32_LIVE_PREFLIGHT configured=true isolated=true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val now = System.currentTimeMillis()
            db.profileDao().insert(ProfileEntity(userUid = "synthetic-f32", email = "synthetic@example.test",
                educationLevel = "THPT", updatedAt = now))
            val conversation = db.conversationDao().insertConversation(ConversationEntity(
                title = "Dữ liệu kiểm thử tự tạo", subject = "MATH", createdAt = now, updatedAt = now))
            db.conversationDao().insertMessage(MessageEntity(conversationLocalId = conversation,
                sender = "user", content = "Câu hỏi kiểm thử", createdAt = now))
            val client = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()
            val pdf = PdfRasterizer(context)
            val openAi = OpenAiProvider(client, AppJson, pdf)
            val ocr = OnDeviceOcr()
            val ai = AiRepositoryImpl(
                db, AiGateway(DeepSeekProvider(openAi), openAi, AiProviderHealth(context)),
                db.aiUsageDao(), db.profileDao(), db.conversationDao(), ocr, pdf,
                AttachmentContentExtractor(context, ocr, pdf), OnDeviceTranslator(), ImageGenClient(),
                db.outboxDao(), ConfigRepositoryImpl(db.configDao()), SyncScheduler(context), AppJson)
            val cache = ProgressInsightRepositoryImpl(db, progressFiles(db))
            val result = GetInsightsUseCase(ProgressRepositoryImpl(db, progressFiles(db)), ai, Clock.systemUTC(), cache) { true }(ProgressPeriod.ALL)
            if (result is AppResult.Error) {
                println("F32_LIVE_FAILED code=" + result.code + " http=" + result.httpStatus)
                fail("Gateway thật chưa trả nhận xét hợp lệ; xem mã lỗi ở dòng F32_LIVE_FAILED.")
            }
            val report = (result as AppResult.Success).data
            assertTrue(report.content.summary.isNotBlank())
            assertTrue(report.savedLocally)
            assertEquals(report.content, cache.observe("ALL", null, null).first().report!!.content)
            assertEquals(1, db.aiUsageDao().countSince(listOf("insight"), DateUtils.startOfTodayMillis()))
            assertEquals(0L, db.gamificationDao().sumXp())
            println("F32_LIVE_SUCCESS cached=true usage=1 xp=0 synthetic=true")
        } finally { db.close() }
    }
}
