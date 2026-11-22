package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.BuildConfig
import com.aistudymentor.data.local.AppDatabase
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
import com.aistudymentor.utils.AppConstants.ConfigKey
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * A1b-M4 — opt-in (`-e ai_live true`): gọi AI THẬT bằng khóa debug qua `AiRepositoryImpl` ⇒ kiểm `ai_usage_logs.provider`
 * = `provider` của vị trí AI đã trả lời. Room trong bộ nhớ (không đụng DB chính), không in khóa / nội dung trả lời.
 */
class AiSlotLiveTest {
    private lateinit var db: AppDatabase
    private lateinit var ai: AiRepositoryImpl
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun setUp() {
        assumeTrue("Chỉ chạy khi -e ai_live true", InstrumentationRegistry.getArguments().getString("ai_live") == "true")
        assumeTrue("Chưa có khóa debug", BuildConfig.DEEPSEEK_KEY_MAIN.isNotBlank() && BuildConfig.OPENAI_API_KEY.isNotBlank())
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val pdf = PdfRasterizer(context)
        val openAi = OpenAiProvider(OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build(), AppJson, pdf)
        val ocr = OnDeviceOcr()
        // Health riêng của test ⇒ xóa khóa cũ để lượt gọi không bị bỏ qua
        val health = AiProviderHealth(context).also { h -> listOf("deepseek", "vilao").forEach { h.clear(AiProviderHealth.keyFor(it, DeepSeekProvider.DEFAULT_MAIN_MODEL)) } }
        ai = AiRepositoryImpl(db, AiGateway(DeepSeekProvider(openAi), openAi, health), db.aiUsageDao(), db.profileDao(),
            db.conversationDao(), ocr, pdf, AttachmentContentExtractor(context, ocr, pdf), OnDeviceTranslator(), ImageGenClient(),
            db.outboxDao(), ConfigRepositoryImpl(db.configDao()), SyncScheduler(context), AppJson)
    }

    @After fun tearDown() { if (::db.isInitialized) db.close() }

    private fun logs(): List<Triple<String, String, String>> =
        db.openHelper.readableDatabase.query("SELECT provider, model, status FROM ai_usage_logs ORDER BY created_at, local_id").use { c ->
            generateSequence { if (c.moveToNext()) Triple(c.getString(0), c.getString(1), c.getString(2)) else null }.toList()
        }

    @Test fun viTriChinh_TraLoi_LogProviderDeepseek() = runBlocking {
        val res = ai.improve("x + 2 = 5 nên x = 3.", "Giải thích ngắn gọn hơn")

        assertTrue("AI thật lỗi: $res", res is AppResult.Success)
        assertEquals(listOf("deepseek" to "success"), logs().map { it.first to it.third })
    }

    @Test fun viTriChinhHong_ChuyenDuPhong_LogProviderVilao() = runBlocking {
        // Vị trí chính trỏ tới cổng đóng ⇒ lỗi kết nối ⇒ dự phòng Vilao trả lời
        db.configDao().upsertAll(listOf(AppSettingEntity(ConfigKey.AI_PRIMARY_BASE_URL, "\"http://localhost:1/v1\"", 0)))

        val res = ai.improve("x + 2 = 5 nên x = 3.", "Giải thích ngắn gọn hơn")

        assertTrue("AI thật lỗi: $res", res is AppResult.Success)
        assertEquals(listOf("deepseek" to "error", "vilao" to "success"), logs().map { it.first to it.third })
    }
}
