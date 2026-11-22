package com.aistudymentor.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.NotificationEntity
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A4-M4 — đã đọc thông báo: `is_read` + `row_version` theo D2 + Outbox trong 1 transaction, rồi hẹn đồng bộ (11 Mục 3.2). */
class NotificationRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: NotificationRepositoryImpl
    private var scheduled = 0

    private inner class CountingScheduler(context: Context) : SyncScheduler(context) {
        override fun enqueue() { scheduled++ }
    }

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repo = NotificationRepositoryImpl(db, db.notificationDao(), db.outboxDao(), CountingScheduler(context))
    }

    @After fun tearDown() { db.close() }

    private suspend fun synced(uid: String, version: Int = 2, read: Boolean = false, sentAt: Long = 100) =
        db.notificationDao().insert(NotificationEntity(uid = uid, type = "system", title = "T $uid", body = "B", isRead = read,
            sentAt = sentAt, createdAt = sentAt, rowVersion = version))

    @Test fun t11_daDoc_VersionTheoD2_GhiOutbox_HenDongBo() = runBlocking {
        synced("n1", version = 2)                                             // bản đã đồng bộ (không còn Outbox)

        assertTrue(repo.markRead("n1") is AppResult.Success)

        val n = db.notificationDao().findByUid("n1")!!
        assertEquals(true to 3, n.isRead to n.rowVersion)
        assertEquals(3, db.outboxDao().find(SyncEntity.NOTIFICATION, "n1")!!.queuedVersion)
        assertEquals(1, scheduled)
    }

    @Test fun t12_daDocRoi_KhongDoiVersion_KhongThemOutbox() = runBlocking {
        synced("n1", version = 4, read = true)

        assertTrue(repo.markRead("n1") is AppResult.Success)

        assertEquals(4, db.notificationDao().findByUid("n1")!!.rowVersion)
        assertEquals(null, db.outboxDao().find(SyncEntity.NOTIFICATION, "n1"))
        assertEquals(0, scheduled)
    }

    @Test fun t12b_soChuaDoc_GiamSauKhiDoc() = runBlocking {
        synced("a"); synced("b"); synced("c", read = true)
        assertEquals(2, repo.observeUnreadCount().first())

        repo.markRead("a")

        assertEquals(1, repo.observeUnreadCount().first())
        assertEquals(listOf("a", "b", "c").toSet(), repo.observeNotifications().first().map { it.uid }.toSet())
    }

    @Test fun t12c_khongCoThongBao_Loi() = runBlocking {
        assertTrue(repo.markRead("khong-co") is AppResult.Error)
    }
}
