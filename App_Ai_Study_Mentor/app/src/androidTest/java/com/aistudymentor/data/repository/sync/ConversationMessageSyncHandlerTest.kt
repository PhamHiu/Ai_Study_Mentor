package com.aistudymentor.data.repository.sync

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.ConversationSummaryEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.remote.dto.record.ConversationDto
import com.aistudymentor.data.remote.dto.record.MessageDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.RequestState
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

/** A2-M5 — `conversation` (+ summary) và `message` (cha / con, không CASCADE nhầm, GHI NHỚ #13). */
class ConversationMessageSyncHandlerTest {
    private lateinit var db: AppDatabase
    private lateinit var conversation: ConversationSyncHandler
    private lateinit var message: MessageSyncHandler
    private val t = Instant.parse("2026-11-22T05:00:00Z").toEpochMilli()
    private val iso = "2026-11-22T05:00:00Z"
    private val dao get() = db.conversationDao()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        conversation = ConversationSyncHandler(db); message = MessageSyncHandler(db)
    }

    @After fun tearDown() { db.close() }

    private inline fun <reified T> item(uid: String, dto: T, version: Int) =
        SyncItemDto(uid = uid, rowVersion = version, seq = 10, data = AppJson.encodeToJsonElement(dto))

    private fun deleted(uid: String, version: Int) = SyncItemDto(uid = uid, rowVersion = version, deleted = true, seq = 11, data = JsonObject(emptyMap()))

    private suspend fun conv(uid: String = "c1", version: Int = 1): ConversationEntity {
        val c = ConversationEntity(uid = uid, title = "Toán", subject = "MATH", createdAt = t, updatedAt = t, rowVersion = version)
        return c.copy(localId = dao.insertConversation(c))
    }

    private suspend fun msg(convLocalId: Long, uid: String = "m1", sender: String = "ai"): MessageEntity {
        val m = MessageEntity(uid = uid, conversationLocalId = convLocalId, sender = sender, content = "x = 2",
            requestId = if (sender == "user") "r-$uid" else null, createdAt = t)   // như app: chỉ tin user có requestId
        return m.copy(localId = dao.insertMessage(m))
    }

    private fun count(table: String) = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }

    // 34
    @Test fun t34_conversation_loadChange_KemSummary_DaXoaThiNull() = runBlocking {
        val c = conv(version = 3)
        dao.upsertSummary(ConversationSummaryEntity(c.localId, "Tóm tắt", t))

        val change = conversation.loadChange("c1")!!

        assertEquals(SyncEntity.CONVERSATION to 3, change.entity to change.rowVersion)
        assertEquals(ConversationDto("Toán", "MATH", false, "Tóm tắt", iso, iso), AppJson.decodeFromJsonElement(ConversationDto.serializer(), change.data))
        dao.deleteConversation(c.localId)
        assertNull(conversation.loadChange("c1"))
    }

    // 35
    @Test fun t35_conversation_ghiDe_TinNhanConConNguyen() = runBlocking {
        val c = conv(version = 1)
        msg(c.localId)

        conversation.applyPulled(item("c1", ConversationDto("Toán mới", "MATH", true, "Tóm tắt mới", iso, iso), version = 2), hasPendingChange = false)

        val saved = dao.findConversationByUid("c1")!!
        assertEquals(listOf<Any?>(c.localId, "Toán mới", true, 2), listOf(saved.localId, saved.title, saved.isFavorite, saved.rowVersion))
        assertEquals("Tóm tắt mới", dao.getSummary(c.localId)!!.summary)
        assertEquals("không REPLACE ⇒ không CASCADE xóa con", 1, dao.countMessages(c.localId))
    }

    @Test fun t35b_conversation_mayChuaCo_Them() = runBlocking {
        assertTrue(conversation.applyPulled(item("c9", ConversationDto("Lý", "PHYSICS", false, null, iso, iso), version = 4), false))

        val saved = dao.findConversationByUid("c9")!!
        assertEquals(listOf<Any?>("Lý", "PHYSICS", 4, t), listOf(saved.title, saved.subject, saved.rowVersion, saved.createdAt))
        assertNull(dao.getSummary(saved.localId))
    }

    // 36
    @Test fun t36_conversation_daXoa_XoaCaConVaOutbox() = runBlocking {
        val c = conv()
        msg(c.localId, "m1"); msg(c.localId, "m2", sender = "user")
        db.outboxDao().enqueue(SyncEntity.CONVERSATION, "c1", 2, now = t)
        db.outboxDao().enqueue(SyncEntity.MESSAGE, "m2", 1, now = t)

        assertTrue(conversation.applyPulled(deleted("c1", 3), hasPendingChange = true))

        assertNull(dao.findConversationByUid("c1"))
        assertEquals(0, count("messages"))
        assertNull(db.outboxDao().find(SyncEntity.CONVERSATION, "c1"))
        assertNull("dòng chờ của tin nhắn con cũng bỏ", db.outboxDao().find(SyncEntity.MESSAGE, "m2"))
    }

    // 37
    @Test fun t37_message_chuaCoHoiThoaiCha_TraFalse_KhongGhi() = runBlocking {
        val ok = message.applyPulled(item("m1", MessageDto("c-chua-co", "ai", "x = 2", createdAt = iso), version = 1), false)

        assertFalse(ok)
        assertEquals(0, count("messages"))
    }

    // 38
    @Test fun t38_message_daXoaMaChuaCoCha_BoQua_TraTrue() = runBlocking {
        assertTrue(message.applyPulled(deleted("m-khong-co", 2), false))
    }

    // 39
    @Test fun t39_message_khoiPhuc_UserCompleted_AiNull_BoUriMay() = runBlocking {
        conv()

        message.applyPulled(item("mu", MessageDto("c1", "user", "1 + 1 = ?", imageUrl = "https://s.test/a.jpg", requestId = "r1", createdAt = iso), 1), false)
        message.applyPulled(item("ma", MessageDto("c1", "ai", "2", bookmark = true, createdAt = iso), 1), false)

        val u = dao.findMessageByUid("mu")!!; val a = dao.findMessageByUid("ma")!!
        assertEquals(listOf<Any?>(RequestState.COMPLETED, null, "https://s.test/a.jpg"), listOf(u.requestState, u.localAttachmentUri, u.imageUrl))
        assertEquals(listOf<Any?>(null, true), listOf(a.requestState, a.bookmark))
    }

    @Test fun t39b_message_loadChange_CoConversationUid() = runBlocking {
        val c = conv()
        msg(c.localId, "m1")

        val change = message.loadChange("m1")!!

        assertEquals(MessageDto("c1", "ai", "x = 2", createdAt = iso), AppJson.decodeFromJsonElement(MessageDto.serializer(), change.data))
    }

    @Test fun t39c_message_ghiDe_GiuRequestStateVaUriMay() = runBlocking {
        val c = conv()
        dao.insertMessage(MessageEntity(uid = "m1", conversationLocalId = c.localId, sender = "user", content = "cũ", requestId = "r1",
            requestState = RequestState.COMPLETED, createdAt = t, localAttachmentUri = "content://anh"))

        message.applyPulled(item("m1", MessageDto("c1", "user", "cũ", bookmark = true, requestId = "r1", createdAt = iso), version = 2), false)

        val m = dao.findMessageByUid("m1")!!
        assertEquals(listOf<Any?>(true, 2, RequestState.COMPLETED, "content://anh"), listOf(m.bookmark, m.rowVersion, m.requestState, m.localAttachmentUri))
    }
}
