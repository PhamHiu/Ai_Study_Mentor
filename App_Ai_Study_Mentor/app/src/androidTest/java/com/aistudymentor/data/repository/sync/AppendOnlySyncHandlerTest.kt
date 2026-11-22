package com.aistudymentor.data.repository.sync

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.AiUsageLogEntity
import com.aistudymentor.data.local.entity.FeedbackEntity
import com.aistudymentor.data.local.entity.XpLedgerEntity
import com.aistudymentor.data.remote.dto.record.AiUsageLogDto
import com.aistudymentor.data.remote.dto.record.FeedbackDto
import com.aistudymentor.data.remote.dto.record.XpEntryDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

/** A2-M3 — 3 loại chỉ thêm (`xp`, `ai_usage`, `feedback`): snapshot push + áp dụng pull (11 Mục 2.7, 3.1). */
class AppendOnlySyncHandlerTest {
    private lateinit var db: AppDatabase
    private lateinit var xp: XpSyncHandler
    private lateinit var aiUsage: AiUsageSyncHandler
    private lateinit var feedback: FeedbackSyncHandler
    private val t = Instant.parse("2026-11-22T05:00:00Z").toEpochMilli()
    private val iso = "2026-11-22T05:00:00Z"

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        xp = XpSyncHandler(db); aiUsage = AiUsageSyncHandler(db); feedback = FeedbackSyncHandler(db)
    }

    @After fun tearDown() { db.close() }

    private inline fun <reified T> item(uid: String, dto: T, version: Int = 1) =
        SyncItemDto(uid = uid, rowVersion = version, seq = 10, data = AppJson.encodeToJsonElement(dto))

    // 23
    @Test fun t23_loadChange_DungDto_Version1() = runBlocking {
        val x = XpLedgerEntity(sourceType = "chat", sourceRefUid = "m1", xpAmount = 5, createdAt = t).also { db.gamificationDao().insertXp(it) }
        val a = AiUsageLogEntity(feature = "chat", provider = "deepseek", model = "deepseek-v4.1-flash", inputTokens = 7,
            outputTokens = 3, status = "success", createdAt = t).also { db.aiUsageDao().insert(it) }
        val f = FeedbackEntity(category = "bug", content = "Lỗi", createdAt = t, updatedAt = t).also { db.feedbackDao().insert(it) }

        val cx = xp.loadChange(x.uid)!!; val ca = aiUsage.loadChange(a.uid)!!; val cf = feedback.loadChange(f.uid)!!

        assertEquals(listOf(SyncEntity.XP, SyncEntity.AI_USAGE, SyncEntity.FEEDBACK), listOf(cx.entity, ca.entity, cf.entity))
        assertEquals(listOf(1, 1, 1), listOf(cx.rowVersion, ca.rowVersion, cf.rowVersion))
        assertEquals(XpEntryDto("chat", "m1", 5, iso), AppJson.decodeFromJsonElement(XpEntryDto.serializer(), cx.data))
        assertEquals(AiUsageLogDto("chat", "deepseek", "deepseek-v4.1-flash", 7, 3, "success", null, iso),
            AppJson.decodeFromJsonElement(AiUsageLogDto.serializer(), ca.data))
        assertEquals(FeedbackDto(category = "bug", content = "Lỗi", createdAt = iso), AppJson.decodeFromJsonElement(FeedbackDto.serializer(), cf.data))
    }

    // 24
    @Test fun t24_loadChange_KhongCo_Null() = runBlocking {
        assertNull(xp.loadChange("khong-co")); assertNull(aiUsage.loadChange("khong-co")); assertNull(feedback.loadChange("khong-co"))
    }

    // 25
    @Test fun t25_applyPulled_ThemMoiDungField() = runBlocking {
        assertTrue(xp.applyPulled(item("x1", XpEntryDto("quiz", "a1", 20, iso)), hasPendingChange = false))
        assertTrue(aiUsage.applyPulled(item("a1", AiUsageLogDto("chat", "vilao", "vgpt/gpt-6.1-sol", 1, 2, "error", "HTTP 500", iso)), false))
        assertTrue(feedback.applyPulled(item("f1", FeedbackDto("bug", "Lỗi", "done", "Đã sửa", iso)), false))

        val x = db.gamificationDao().findXpByUid("x1")!!
        assertEquals(listOf<Any>("quiz", "a1", 20, t), listOf(x.sourceType, x.sourceRefUid, x.xpAmount, x.createdAt))
        val a = db.aiUsageDao().findByUid("a1")!!
        assertEquals(listOf<Any?>("vilao", "vgpt/gpt-6.1-sol", "error", "HTTP 500", t), listOf(a.provider, a.model, a.status, a.errorMessage, a.createdAt))
        val f = db.feedbackDao().findByUid("f1")!!
        assertEquals(listOf<Any?>("bug", "Lỗi", "done", "Đã sửa", t), listOf(f.category, f.content, f.status, f.adminNote, f.createdAt))
    }

    // 26
    @Test fun t26_apDungLaiCungTrang_KhongThemTrung() = runBlocking {
        val x = item("x1", XpEntryDto("quiz", "a1", 20, iso))
        val a = item("a1", AiUsageLogDto("chat", "vilao", "m", 1, 2, "success", null, iso))
        val f = item("f1", FeedbackDto("bug", "Lỗi", createdAt = iso))
        repeat(2) { xp.applyPulled(x, false); aiUsage.applyPulled(a, false); feedback.applyPulled(f, false) }

        val count = { sql: String -> db.openHelper.readableDatabase.query(sql).use { it.moveToFirst(); it.getInt(0) } }
        assertEquals(listOf(1, 1, 1), listOf(count("SELECT COUNT(*) FROM xp_ledger"), count("SELECT COUNT(*) FROM ai_usage_logs"),
            count("SELECT COUNT(*) FROM feedback")))
    }

    // 27
    @Test fun t27_feedback_ConOutbox_VanNhanTraLoiAdmin_GiuNoiDungMay() = runBlocking {
        val f = FeedbackEntity(uid = "f1", category = "bug", content = "Nội dung máy", createdAt = t, updatedAt = t).also { db.feedbackDao().insert(it) }

        feedback.applyPulled(item("f1", FeedbackDto("bug", "Nội dung server", "processing", "Đang xem", iso)), hasPendingChange = true)

        val saved = db.feedbackDao().findByUid(f.uid)!!
        assertEquals(listOf<Any?>("Nội dung máy", "processing", "Đang xem"), listOf(saved.content, saved.status, saved.adminNote))
    }

    @Test fun t27b_feedback_AdminSua_KhongConOutbox_CapNhat() = runBlocking {
        db.feedbackDao().insert(FeedbackEntity(uid = "f1", category = "bug", content = "Lỗi", createdAt = t, updatedAt = t))

        feedback.applyPulled(item("f1", FeedbackDto("bug", "Lỗi", "done", "Đã sửa", iso)), hasPendingChange = false)   // cùng version 1, khác nội dung

        val saved = db.feedbackDao().findByUid("f1")!!
        assertEquals("done" to "Đã sửa", saved.status to saved.adminNote)
    }
}
