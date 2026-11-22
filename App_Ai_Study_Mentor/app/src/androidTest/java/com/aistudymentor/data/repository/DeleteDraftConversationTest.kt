package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppConstants.SyncState
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * A0-M4 — `deleteDraftConversation` theo D5 (11, Mục 3.7; GHI NHỚ #5): 1 transaction — xóa Room (CASCADE tin nhắn)
 * + dấu xóa Outbox `conversation` với `row_version + 1` ⇒ lúc gửi không còn bản ghi ⇒ gửi `deleted = true`
 * ⇒ server xóa mềm hội thoại + tin nhắn, máy khác xóa theo.
 */
class DeleteDraftConversationTest {
    private lateinit var db: AppDatabase
    private lateinit var chat: ChatRepositoryImpl
    private var scheduled = 0
    private val now = Instant.parse("2026-11-22T05:00:00Z").toEpochMilli()

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        chat = ChatRepositoryImpl(context, db, db.conversationDao(), db.gamificationDao(), db.profileDao(), db.gameDao(),
            db.outboxDao(), Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)) { scheduled++ }
    }

    @After fun tearDown() { db.close() }

    @Test fun nhapDaXepBackup_Xoa_ConDauXoaTrongOutbox() = runBlocking {
        val draft = (chat.saveQuestion(null, "Câu hỏi nháp", null) as AppResult.Success).data   // hội thoại v1 + tin nhắn v1, PENDING
        val conv = db.conversationDao().getConversation(draft.conversationLocalId)!!
        val msg = db.conversationDao().getMessage(draft.messageLocalId)!!
        scheduled = 0

        chat.deleteDraftConversation(draft.conversationLocalId)

        assertNull(db.conversationDao().getConversation(draft.conversationLocalId))
        assertNull("CASCADE: tin nhắn của nháp cũng xóa", db.conversationDao().getMessage(draft.messageLocalId))
        val tombstone = db.outboxDao().find(SyncEntity.CONVERSATION, conv.uid)!!
        assertEquals(2, tombstone.queuedVersion)                                     // D5: row_version + 1
        assertEquals(SyncState.PENDING, tombstone.status)
        // Dòng tin nhắn vẫn ở lại ⇒ lúc gửi không còn bản ghi ⇒ gửi xóa (server cũng xóa mềm theo hội thoại)
        assertEquals(1, db.outboxDao().find(SyncEntity.MESSAGE, msg.uid)!!.queuedVersion)
        assertEquals("Hẹn đồng bộ sau khi commit", 1, scheduled)
    }

    @Test fun nhapDaDongBo_Xoa_DauXoaVersionMoi() = runBlocking {
        val c = ConversationEntity(title = "Nháp cũ", createdAt = now, updatedAt = now, rowVersion = 3)   // đã lên server ở v3
        val id = db.conversationDao().insertConversation(c)

        chat.deleteDraftConversation(id)

        assertNull(db.conversationDao().getConversation(id))
        assertEquals(4, db.outboxDao().find(SyncEntity.CONVERSATION, c.uid)!!.queuedVersion)
    }

    @Test fun khongTonTai_KhongLoi_KhongGhiOutbox() = runBlocking {
        chat.deleteDraftConversation(987654L)

        assertEquals(0, db.outboxDao().countPending())
        assertEquals(0, scheduled)
    }
}
