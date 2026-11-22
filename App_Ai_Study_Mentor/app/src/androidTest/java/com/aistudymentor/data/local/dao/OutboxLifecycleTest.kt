package com.aistudymentor.data.local.dao

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppConstants.Sync
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppConstants.SyncState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * A2-M1 — vòng đời dòng Outbox (11 Mục 2.3, 3.4 D6, 3.9 D8): lấy lô PENDING cha trước con ⇒ SYNCING ⇒
 * PENDING (mất mạng) / thử lại (5xx, RETRY) / FAILED (REJECTED, vượt MAX_RETRY) ⇒ tự gửi lại lỗi tạm sau 24 giờ.
 */
class OutboxLifecycleTest {
    private lateinit var db: AppDatabase
    private lateinit var outbox: OutboxDao
    private val t0 = 1_000_000L
    private val day = 24 * 60 * 60 * 1000L

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        outbox = db.outboxDao()
    }

    @After fun tearDown() { db.close() }

    private suspend fun row(entity: String, uid: String) = outbox.find(entity, uid)!!

    private suspend fun add(entity: String, uid: String, at: Long = t0): Long {
        outbox.enqueue(entity, uid, 1, now = at)
        return row(entity, uid).localId
    }

    @Test fun t01_loChiLayPending() = runBlocking {
        val a = add(SyncEntity.MESSAGE, "a"); val b = add(SyncEntity.MESSAGE, "b"); add(SyncEntity.MESSAGE, "c")
        outbox.markSyncing(listOf(a), now = t0)
        outbox.markFailed(b, ErrorCode.VALIDATION, now = t0)

        assertEquals(listOf("c"), outbox.getPendingBatch(100).map { it.entityUid })
    }

    @Test fun t02_loSapChaTruocConRoiTheoThoiGian() = runBlocking {
        add(SyncEntity.FEEDBACK, "f", at = t0)
        add(SyncEntity.MESSAGE, "m2", at = t0 + 2)
        add(SyncEntity.MESSAGE, "m1", at = t0 + 1)
        add(SyncEntity.CONVERSATION, "c", at = t0 + 9)        // tạo SAU tin nhắn vẫn phải gửi TRƯỚC
        add(SyncEntity.PROFILE, "p", at = t0 + 10)

        assertEquals(listOf("p", "c", "m1", "m2", "f"), outbox.getPendingBatch(100).map { it.entityUid })
    }

    @Test fun t03_loDungGioiHan() = runBlocking {
        repeat(Sync.PUSH_BATCH + 5) { add(SyncEntity.XP, "x$it", at = t0 + it) }

        assertEquals(Sync.PUSH_BATCH, outbox.getPendingBatch(Sync.PUSH_BATCH).size)
    }

    @Test fun t04_markSyncing_ChiCacIdTruyenVao() = runBlocking {
        val a = add(SyncEntity.XP, "a"); add(SyncEntity.XP, "b")

        outbox.markSyncing(listOf(a), now = t0 + 1)

        assertEquals(SyncState.SYNCING, row(SyncEntity.XP, "a").status)
        assertEquals(SyncState.PENDING, row(SyncEntity.XP, "b").status)
    }

    @Test fun t05_matMang_VePending_KhongTangRetry() = runBlocking {
        val a = add(SyncEntity.XP, "a")
        outbox.markSyncing(listOf(a), now = t0)

        outbox.markPending(a, ErrorCode.NETWORK, now = t0 + 1)

        val r = row(SyncEntity.XP, "a")
        assertEquals(Triple(SyncState.PENDING, ErrorCode.NETWORK, 0), Triple(r.status, r.lastError, r.retryCount))
    }

    @Test fun t06_markRetry_TangRetry_VanPending() = runBlocking {
        val a = add(SyncEntity.XP, "a")

        outbox.markRetry(a, ErrorCode.SERVER_ERROR, now = t0 + 1)

        val r = row(SyncEntity.XP, "a")
        assertEquals(Triple(SyncState.PENDING, ErrorCode.SERVER_ERROR, 1), Triple(r.status, r.lastError, r.retryCount))
    }

    @Test fun t07_loiLanThuSau_VuotMaxRetry_Failed() = runBlocking {
        val a = add(SyncEntity.XP, "a")

        repeat(Sync.MAX_RETRY) { outbox.markRetry(a, ErrorCode.SERVER_ERROR, now = t0 + it) }
        assertEquals("lần thứ ${Sync.MAX_RETRY} vẫn thử lại", SyncState.PENDING, row(SyncEntity.XP, "a").status)

        outbox.markRetry(a, ErrorCode.SERVER_ERROR, now = t0 + 9)          // 500 lần thứ 6 (11 Mục 3.4)
        assertEquals(SyncState.FAILED, row(SyncEntity.XP, "a").status)
    }

    @Test fun t08_rejected_Failed() = runBlocking {
        val a = add(SyncEntity.FEEDBACK, "f")

        outbox.markFailed(a, ErrorCode.VALIDATION, now = t0 + 1)

        val r = row(SyncEntity.FEEDBACK, "f")
        assertEquals(SyncState.FAILED to ErrorCode.VALIDATION, r.status to r.lastError)
    }

    @Test fun t09_resetSyncing_WorkerChetGiuaChung() = runBlocking {
        val a = add(SyncEntity.XP, "a"); val b = add(SyncEntity.XP, "b")
        outbox.markSyncing(listOf(a, b), now = t0)

        outbox.resetSyncing(now = t0 + 1)

        assertEquals(listOf(SyncState.PENDING, SyncState.PENDING), listOf(row(SyncEntity.XP, "a").status, row(SyncEntity.XP, "b").status))
    }

    @Test fun t10_D6_loiTamCuHon24h_GuiLai() = runBlocking {
        val ids = listOf(ErrorCode.SERVER_ERROR, ErrorCode.PARENT_MISSING, ErrorCode.NETWORK).mapIndexed { i, err ->
            add(SyncEntity.MESSAGE, "m$i").also { outbox.markFailed(it, err, now = t0) }
        }

        outbox.resetStaleFailed(before = t0 + 1, now = t0 + day + 1)

        ids.indices.forEach { i ->
            val r = row(SyncEntity.MESSAGE, "m$i")
            assertEquals(SyncState.PENDING to 0, r.status to r.retryCount)
        }
    }

    @Test fun t11_D6_loiDuLieuHoacChua24h_GiuFailed() = runBlocking {
        add(SyncEntity.MESSAGE, "v").also { outbox.markFailed(it, ErrorCode.VALIDATION, now = t0) }
        add(SyncEntity.MESSAGE, "f").also { outbox.markFailed(it, ErrorCode.FORBIDDEN, now = t0) }
        add(SyncEntity.MESSAGE, "moi").also { outbox.markFailed(it, ErrorCode.SERVER_ERROR, now = t0 + day) }

        outbox.resetStaleFailed(before = t0 + 1, now = t0 + day + 1)

        listOf("v", "f", "moi").forEach { assertEquals(it, SyncState.FAILED, row(SyncEntity.MESSAGE, it).status) }
    }

    @Test fun t12_D8_demTrangThai() = runBlocking {
        val a = add(SyncEntity.XP, "a"); val b = add(SyncEntity.XP, "b"); add(SyncEntity.XP, "c"); add(SyncEntity.XP, "d")
        outbox.markSyncing(listOf(a), now = t0)
        outbox.markFailed(b, ErrorCode.VALIDATION, now = t0)

        assertEquals(1, outbox.countFailed())
        assertEquals(OutboxCounts(pending = 2, syncing = 1, failed = 1), outbox.observeCounts().first())
    }

    @Test fun t12b_D8_hangChoTrong_DemBang0() = runBlocking {
        assertEquals(OutboxCounts(0, 0, 0), outbox.observeCounts().first())
    }

    @Test fun t13_D2_sauLoiGui_SuaTiep_Tang1() = runBlocking {
        val a = add(SyncEntity.CONVERSATION, "c")
        outbox.markRetry(a, ErrorCode.SERVER_ERROR, now = t0 + 1)          // bản 1 có thể đã tới server

        assertEquals(2, outbox.nextVersion(SyncEntity.CONVERSATION, "c", current = 1))
    }

    @Test fun t13b_D6_guiLaiSau24h_VanGiuLastError_SuaTiepVanTang1() = runBlocking {
        // last_error giữ lại khi đưa về PENDING ⇒ D2 vẫn coi "có thể đã tới server" ⇒ sửa tiếp +1, không ghi đè bản cũ
        val a = add(SyncEntity.CONVERSATION, "c")
        outbox.markFailed(a, ErrorCode.SERVER_ERROR, now = t0)
        outbox.resetStaleFailed(before = t0 + 1, now = t0 + day + 1)

        assertEquals(ErrorCode.SERVER_ERROR, row(SyncEntity.CONVERSATION, "c").lastError)
        assertEquals(2, outbox.nextVersion(SyncEntity.CONVERSATION, "c", current = 1))
    }
}
