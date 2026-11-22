package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

/**
 * A0-M2 — D2 (11, Mục 3.2) ở Chat + History: sửa nhiều lần khi bản hiện tại CHƯA gửi ⇒ `row_version` chỉ tăng 1 lần
 * so với bản đã gửi; đã gửi / lỗi ⇒ +1. Outbox `queued_version` luôn = `row_version` bản ghi.
 * "Đã gửi" = bản ghi có trong Room nhưng KHÔNG còn dòng Outbox (như sau `deleteIfSent`).
 */
class ChatHistoryD2Test {
    private lateinit var db: AppDatabase
    private lateinit var chat: ChatRepositoryImpl
    private lateinit var history: HistoryRepositoryImpl
    private val now = Instant.parse("2026-11-22T05:00:00Z").toEpochMilli()

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        chat = ChatRepositoryImpl(context, db, db.conversationDao(), db.gamificationDao(), db.profileDao(), db.gameDao(),
            db.outboxDao(), Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)) {}
        history = HistoryRepositoryImpl(db, db.conversationDao(), db.outboxDao()) {}
    }

    @After fun tearDown() { db.close() }

    /** Hội thoại đã đồng bộ ở [version] (không còn dòng Outbox). */
    private suspend fun syncedConversation(version: Int = 1): ConversationEntity {
        val c = ConversationEntity(title = "Toán", createdAt = now, updatedAt = now, rowVersion = version)
        return c.copy(localId = db.conversationDao().insertConversation(c))
    }

    /** Tin nhắn đã đồng bộ ở [version]. */
    private suspend fun syncedMessage(conversationLocalId: Long, sender: String = "ai", version: Int = 1): MessageEntity {
        val m = MessageEntity(conversationLocalId = conversationLocalId, sender = sender, content = "x = 2",
            requestId = UUID.randomUUID().toString(), requestState = "COMPLETED", createdAt = now, rowVersion = version)
        return m.copy(localId = db.conversationDao().insertMessage(m))
    }

    private suspend fun convVersion(localId: Long) = db.conversationDao().getConversation(localId)!!.rowVersion
    private suspend fun msgVersion(localId: Long) = db.conversationDao().getMessage(localId)!!.rowVersion
    private suspend fun queued(entity: String, uid: String) = db.outboxDao().find(entity, uid)?.queuedVersion

    private fun sql(statement: String) = db.openHelper.writableDatabase.execSQL(statement)

    // ── Hội thoại ──

    @Test fun doiTen2Lan_VaGhim_KhiChuaGui_ChiTang1Lan() = runBlocking {
        val c = syncedConversation(version = 3)

        chat.renameConversation(c.localId, "Tên 1")
        chat.renameConversation(c.localId, "Tên 2")
        chat.toggleConversationFavorite(c.localId)

        assertEquals(4, convVersion(c.localId))
        assertEquals(4, queued(SyncEntity.CONVERSATION, c.uid))
        assertEquals("Tên 2", db.conversationDao().getConversation(c.localId)!!.title)
    }

    @Test fun doiTen_SauKhiDaGui_TangTiep() = runBlocking {
        val c = syncedConversation()
        chat.renameConversation(c.localId, "Tên 1")                                   // ⇒ 2, PENDING
        val row = db.outboxDao().find(SyncEntity.CONVERSATION, c.uid)!!
        db.outboxDao().deleteIfSent(row.localId, sentVersion = 2)                     // gửi xong

        chat.renameConversation(c.localId, "Tên 2")

        assertEquals(3, convVersion(c.localId))
        assertEquals(3, queued(SyncEntity.CONVERSATION, c.uid))
    }

    @Test fun doiTen_DongOutboxCoLoi_TangMot() = runBlocking {
        val c = syncedConversation()
        chat.renameConversation(c.localId, "Tên 1")                                   // ⇒ 2
        sql("UPDATE outbox SET last_error = 'NETWORK'")                               // bản 2 có thể đã tới server

        chat.renameConversation(c.localId, "Tên 2")

        assertEquals(3, convVersion(c.localId))
    }

    @Test fun hoiThem2CauTrongHoiThoaiDaGui_ConversationChiTang1Lan() = runBlocking {
        val c = syncedConversation()

        chat.saveQuestion(c.localId, "Câu 1", null)
        chat.saveQuestion(c.localId, "Câu 2", null)

        assertEquals(2, convVersion(c.localId))
        assertEquals(2, queued(SyncEntity.CONVERSATION, c.uid))
    }

    @Test fun luuCauTraLoiAi_SauCauHoi_ConversationKhongTangThem() = runBlocking {
        val c = syncedConversation()
        val q = (chat.saveQuestion(c.localId, "1 + 1 = ?", null) as AppResult.Success).data      // conversation ⇒ 2 (PENDING)

        val ai = chat.saveAiAnswerAndRewardXp(q.messageLocalId, AiAnswerDto(answer = "2", subject = "MATH", suggestedTitle = "Cộng"), rewardXp = false)

        assertTrue(ai is AppResult.Success)
        assertEquals(2, convVersion(c.localId))
        assertEquals(2, queued(SyncEntity.CONVERSATION, c.uid))
    }

    // ── Tin nhắn ──

    @Test fun bookmark2Lan_KhiChuaGui_ChiTang1Lan() = runBlocking {
        val m = syncedMessage(syncedConversation().localId)

        chat.toggleMessageBookmark(m.localId)
        chat.toggleMessageBookmark(m.localId)

        assertEquals(2, msgVersion(m.localId))
        assertEquals(2, queued(SyncEntity.MESSAGE, m.uid))
        assertFalse(db.conversationDao().getMessage(m.localId)!!.bookmark)
    }

    @Test fun caiThienCauTraLoi2Lan_KhiChuaGui_ChiTang1Lan() = runBlocking {
        val m = syncedMessage(syncedConversation().localId)

        chat.saveImprovedAnswer(m.localId, "Giải thích thêm 1", appendAsExtra = true)
        chat.saveImprovedAnswer(m.localId, "Giải thích thêm 2", appendAsExtra = true)

        assertEquals(2, msgVersion(m.localId))
        assertEquals(2, queued(SyncEntity.MESSAGE, m.uid))
    }

    @Test fun lichSu_Bookmark3Lan_KhiChuaGui_ChiTang1Lan() = runBlocking {
        val m = syncedMessage(syncedConversation().localId)

        repeat(3) { history.toggleBookmark(m.uid) }

        assertEquals(2, msgVersion(m.localId))
        assertEquals(2, queued(SyncEntity.MESSAGE, m.uid))
        assertTrue(db.conversationDao().getMessage(m.localId)!!.bookmark)
    }

    @Test fun banGhiMoiTao_ChuaGui_SuaKhongTangVersion() = runBlocking {
        val q = (chat.saveQuestion(null, "Câu mới", null) as AppResult.Success).data             // hội thoại mới v1 PENDING
        val uid = db.conversationDao().getConversation(q.conversationLocalId)!!.uid

        chat.renameConversation(q.conversationLocalId, "Đặt tên")

        assertEquals(1, convVersion(q.conversationLocalId))                                       // server chưa có bản nào
        assertEquals(1, queued(SyncEntity.CONVERSATION, uid))
    }

    // ── P9: đọc bản ghi trong transaction — không ghi đè bằng bản đọc cũ ──

    @Test fun bookmarkDongThoi20Lan_KhongMatCapNhat() = runBlocking {
        val m = syncedMessage(syncedConversation().localId)

        (1..20).map { async(Dispatchers.IO) { chat.toggleMessageBookmark(m.localId) } }.awaitAll()

        assertFalse("20 lần bật / tắt ⇒ phải về trạng thái ban đầu", db.conversationDao().getMessage(m.localId)!!.bookmark)
    }

    @Test fun danhDauTrung_KhongGhiDeTenVaVersion() = runBlocking {
        val c = syncedConversation()
        val other = syncedConversation()
        chat.renameConversation(c.localId, "Tên mới")                                   // ⇒ v2 PENDING

        chat.setDuplicateOf(c.localId, other.localId)                                   // trường chỉ-app, không Outbox

        val saved = db.conversationDao().getConversation(c.localId)!!
        assertEquals(("Tên mới" to 2), saved.title to saved.rowVersion)
        assertEquals(other.localId, saved.duplicateOfLocalId)
        assertEquals(2, queued(SyncEntity.CONVERSATION, c.uid))
    }

    @Test fun doiTenVaDanhDauTrungDongThoi_VersionKhongLui() = runBlocking {
        val c = syncedConversation()
        val other = syncedConversation()

        (1..20).flatMap { i ->
            listOf(
                async(Dispatchers.IO) { chat.renameConversation(c.localId, "Tên $i") },
                async(Dispatchers.IO) { chat.setDuplicateOf(c.localId, other.localId) }
            )
        }.awaitAll()

        val saved = db.conversationDao().getConversation(c.localId)!!
        // Ghi cả dòng từ bản đọc ngoài transaction ⇒ có thể đè version / tên bằng bản cũ
        assertEquals(queued(SyncEntity.CONVERSATION, c.uid), saved.rowVersion)
        assertTrue(saved.title!!.startsWith("Tên "))
    }

    @Test fun ghimDongThoi20Lan_KhongMatCapNhat() = runBlocking {
        val c = syncedConversation()

        (1..20).map { async(Dispatchers.IO) { chat.toggleConversationFavorite(c.localId) } }.awaitAll()

        assertFalse(db.conversationDao().getConversation(c.localId)!!.isFavorite)
    }
}
