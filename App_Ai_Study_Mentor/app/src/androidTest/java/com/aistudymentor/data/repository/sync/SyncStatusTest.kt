package com.aistudymentor.data.repository.sync

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.repository.SyncRepositoryImpl
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.SecureStorage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A4-M1 — D8 (11 Mục 3.9): trạng thái cả lượt = đang đồng bộ · số chờ / lỗi · lần cuối · lỗi gần nhất, dạng Flow. */
class SyncStatusTest {
    private lateinit var db: AppDatabase
    private lateinit var keep: SyncTestStorage
    private lateinit var repo: SyncRepositoryImpl
    private val running = MutableStateFlow(false)

    /** WorkManager không khởi tạo trong test runner ⇒ giả nguồn "đang chạy". */
    private class FakeScheduler(context: Context, private val running: Flow<Boolean>) : SyncScheduler(context) {
        override fun enqueue() = Unit
        override fun observeRunning(): Flow<Boolean> = running
    }

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        keep = SyncTestStorage(context)
        repo = SyncTestStorage.repository(context, db, FakeSyncServer(), keep.storage, scheduler = FakeScheduler(context, running))
    }

    @After fun tearDown() { db.close(); keep.restore() }

    private suspend fun add(uid: String) { db.outboxDao().enqueue(SyncEntity.XP, uid, 1, now = 0) }

    @Test fun t01_demChoVaLoi_DoiOutboxThiPhatLai() = runBlocking {
        add("a"); add("b"); add("c")
        val ids = listOf("a", "b").map { db.outboxDao().find(SyncEntity.XP, it)!!.localId }
        db.outboxDao().markSyncing(listOf(ids[0]), now = 0)                  // SYNCING vẫn tính là "chờ"
        db.outboxDao().markFailed(ids[1], ErrorCode.VALIDATION, now = 0)

        val s = repo.observeStatus().first()
        assertEquals(2 to 1, s.pending to s.failed)

        db.outboxDao().resetStaleFailed(before = Long.MAX_VALUE, now = 1)    // VALIDATION không đổi ⇒ vẫn 1 lỗi
        add("d")
        assertEquals(3 to 1, repo.observeStatus().first().let { it.pending to it.failed })
    }

    @Test fun t02_lanCuoiVaLoiGanNhat() = runBlocking {
        keep.storage.putString(SecureStorage.KEY_LAST_SYNC_AT, "1234")
        keep.storage.putString(SecureStorage.KEY_LAST_SYNC_ERROR, ErrorCode.NETWORK)

        val s = repo.observeStatus().first()
        assertEquals(1234L to ErrorCode.NETWORK, s.lastSyncAt to s.lastError)

        keep.storage.remove(SecureStorage.KEY_LAST_SYNC_ERROR)               // lượt sau OK ⇒ xóa lỗi
        assertNull(repo.observeStatus().first().lastError)
    }

    @Test fun t03_workDangChay_IsSyncing() = runBlocking {
        assertTrue(!repo.observeStatus().first().isSyncing)
        running.value = true
        assertTrue(repo.observeStatus().first().isSyncing)
    }
}
