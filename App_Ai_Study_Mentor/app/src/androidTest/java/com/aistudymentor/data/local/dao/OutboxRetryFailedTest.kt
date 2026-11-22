package com.aistudymentor.data.local.dao

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppConstants.SyncState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** A4-M2 — D6 (11 Mục 3.4): người dùng bấm "Thử lại" ⇒ mọi `FAILED` (kể cả lỗi dữ liệu) về `PENDING`. */
class OutboxRetryFailedTest {
    private lateinit var db: AppDatabase
    private lateinit var outbox: OutboxDao

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        outbox = db.outboxDao()
    }

    @After fun tearDown() { db.close() }

    private suspend fun add(uid: String): Long { outbox.enqueue(SyncEntity.MESSAGE, uid, 1, now = 0); return outbox.find(SyncEntity.MESSAGE, uid)!!.localId }

    @Test fun t05_moiFailed_VePending_Retry0_GiuLastError() = runBlocking {
        listOf(ErrorCode.VALIDATION, ErrorCode.FORBIDDEN, ErrorCode.PARENT_MISSING).forEachIndexed { i, err ->
            val id = add("m$i")
            repeat(3) { outbox.markRetry(id, err, now = 0) }
            outbox.markFailed(id, err, now = 0)
        }

        assertEquals(3, outbox.retryFailed(now = 5))

        (0..2).forEach {
            val r = outbox.find(SyncEntity.MESSAGE, "m$it")!!
            assertEquals(SyncState.PENDING to 0, r.status to r.retryCount)
            assertEquals("giữ last_error ⇒ D2 vẫn +1 khi sửa tiếp", true, r.lastError != null)
        }
    }

    @Test fun t06_khongDungPendingVaSyncing() = runBlocking {
        val p = add("p"); val s = add("s")
        outbox.markRetry(p, ErrorCode.SERVER_ERROR, now = 0)                 // PENDING, retry 1
        outbox.markSyncing(listOf(s), now = 0)

        assertEquals(0, outbox.retryFailed(now = 5))

        assertEquals(SyncState.PENDING to 1, outbox.find(SyncEntity.MESSAGE, "p")!!.let { it.status to it.retryCount })
        assertEquals(SyncState.SYNCING, outbox.find(SyncEntity.MESSAGE, "s")!!.status)
    }
}
