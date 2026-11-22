package com.aistudymentor.data.repository.sync

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.FeedbackEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.local.entity.NotificationEntity
import com.aistudymentor.data.repository.SyncRepositoryImpl
import com.aistudymentor.utils.AppConstants.Sync
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.SecureStorage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A3a-M4 — máy không đồng bộ quá `TOMBSTONE_DAYS` ⇒ tải lại toàn bộ + đối chiếu (11 Mục 3.7, GHI NHỚ #10). */
class SyncFullResyncTest {
    private lateinit var db: AppDatabase
    private lateinit var server: FakeSyncServer
    private lateinit var repo: SyncRepositoryImpl
    private lateinit var keep: SyncTestStorage
    private val iso = "2026-11-22T05:00:00Z"
    private val day = 24 * 60 * 60 * 1000L
    private val now = 100 * day

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        server = FakeSyncServer(); keep = SyncTestStorage(context)
        repo = SyncTestStorage.repository(context, db, server, keep.storage)
    }

    @After fun tearDown() { db.close(); keep.restore() }

    private fun put(key: String, v: Long) = keep.storage.putString(key, v.toString())
    private fun cursorKey(e: String) = SecureStorage.KEY_PULL_CURSOR_PREFIX + e

    @Test fun t20_canTaiLaiToanBo_DieuKien() {
        assertFalse("chưa từng đồng bộ, chưa có con trỏ ⇒ không", repo.needsFullResync(now))
        put(cursorKey(SyncEntity.MESSAGE), 5)
        assertTrue("có con trỏ mà chưa có last_sync_at ⇒ có", repo.needsFullResync(now))
        put(SecureStorage.KEY_LAST_SYNC_AT, now - Sync.TOMBSTONE_DAYS * day + 1)
        assertFalse("chưa quá 30 ngày ⇒ không", repo.needsFullResync(now))
        put(SecureStorage.KEY_LAST_SYNC_AT, now - Sync.TOMBSTONE_DAYS * day - 1)
        assertTrue("quá 30 ngày ⇒ có", repo.needsFullResync(now))
    }

    @Test fun t20b_taiLaiToanBo_ConTroVe0_KhongBoQuaLoaiNao() = runBlocking {
        SyncEntity.ORDER.forEach { put(cursorKey(it), 50) }
        server.handler = { _, _ -> FakeSyncServer.ok("""{"items":[],"nextAfter":0,"hasMore":false}""") }

        repo.pullAll(SyncEntity.ORDER.associateWith { 0L }, fullResync = true)

        val pulled = server.requests.map { it.url.queryParameter("entity") to it.url.queryParameter("after") }
        assertEquals(SyncEntity.ORDER.map { it to "0" }, pulled)
    }

    @Test fun t21_doiChieu_XoaBanMayKhongCoTrenServer_GiuBanConOutbox() = runBlocking {
        val keepId = db.conversationDao().insertConversation(ConversationEntity(uid = "c-con", createdAt = 0, updatedAt = 0))
        val goneId = db.conversationDao().insertConversation(ConversationEntity(uid = "c-mat", createdAt = 0, updatedAt = 0))
        db.conversationDao().insertConversation(ConversationEntity(uid = "c-chua-gui", createdAt = 0, updatedAt = 0))
        db.outboxDao().enqueue(SyncEntity.CONVERSATION, "c-chua-gui", 1, now = 0)
        db.conversationDao().insertMessage(MessageEntity(uid = "m-mat", conversationLocalId = keepId, sender = "ai", content = "x", createdAt = 0))
        db.conversationDao().insertMessage(MessageEntity(uid = "m-theo-cha", conversationLocalId = goneId, sender = "ai", content = "y", createdAt = 0))
        db.notificationDao().insert(NotificationEntity(uid = "n-mat", type = "system", title = "T", body = "B", createdAt = 0))
        server.handler = { req, _ ->
            when (req.url.queryParameter("entity")) {
                SyncEntity.CONVERSATION -> FakeSyncServer.ok("""{"items":[{"uid":"c-con","rowVersion":1,"seq":3,"data":{"isFavorite":false,
                    "createdAt":"1970-01-01T00:00:00Z","updatedAt":"1970-01-01T00:00:00Z"}}],"nextAfter":3,"hasMore":false}""")
                else -> FakeSyncServer.ok("""{"items":[],"nextAfter":0,"hasMore":false}""")
            }
        }

        assertEquals(SyncOutcome.OK, repo.pullAll(SyncEntity.ORDER.associateWith { 0L }, fullResync = true))

        assertTrue(db.conversationDao().findConversationByUid("c-con") != null)
        assertNull("đã xóa ở máy khác", db.conversationDao().findConversationByUid("c-mat"))
        assertTrue("còn dòng Outbox ⇒ giữ (sẽ push)", db.conversationDao().findConversationByUid("c-chua-gui") != null)
        assertNull(db.conversationDao().findMessageByUid("m-mat"))
        assertNull(db.conversationDao().findMessageByUid("m-theo-cha"))
        assertNull(db.notificationDao().findByUid("n-mat"))
    }

    @Test fun t22_khongDoiChieuLoaiChiThemVaHoSo() = runBlocking {
        db.feedbackDao().insert(FeedbackEntity(uid = "f1", category = "bug", content = "x", createdAt = 0, updatedAt = 0))
        server.handler = { _, _ -> FakeSyncServer.ok("""{"items":[],"nextAfter":0,"hasMore":false}""") }

        repo.pullAll(SyncEntity.ORDER.associateWith { 0L }, fullResync = true)

        assertTrue(db.feedbackDao().findByUid("f1") != null)
    }

    @Test fun t22b_loaiChuaPullTron_KhongDoiChieu() = runBlocking {
        db.conversationDao().insertConversation(ConversationEntity(uid = "c-mat", createdAt = 0, updatedAt = 0))
        server.handler = { req, _ ->
            if (req.url.queryParameter("entity") == SyncEntity.CONVERSATION) FakeSyncServer.offline()
            else FakeSyncServer.ok("""{"items":[],"nextAfter":0,"hasMore":false}""")
        }

        assertEquals(SyncOutcome.RETRY, repo.pullAll(SyncEntity.ORDER.associateWith { 0L }, fullResync = true))

        assertTrue("lỗi giữa chừng ⇒ không xóa", db.conversationDao().findConversationByUid("c-mat") != null)
    }
}
