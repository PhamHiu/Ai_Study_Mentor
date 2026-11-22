package com.aistudymentor.data.local.dao

import com.aistudymentor.data.local.entity.OutboxEntity
import com.aistudymentor.utils.AppConstants.SyncState
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A0-M1 — luật D2 (11, Mục 3.2) "gộp version khi chưa gửi":
 *
 * | Dòng Outbox của bản ghi                                        | row_version   |
 * |----------------------------------------------------------------|---------------|
 * | Không có · đang SYNCING · last_error ≠ null (đã từng gửi)      | +1            |
 * | PENDING và last_error = null (bản hiện tại chưa gửi lần nào)   | giữ nguyên    |
 */
class OutboxVersionTest {

    private fun row(status: String, lastError: String? = null) = OutboxEntity(
        entity = "conversation", entityUid = "u-1", queuedVersion = 3,
        status = status, lastError = lastError, createdAt = 0, updatedAt = 0
    )

    @Test fun khongCoDong_DaDongBo_TangMot() =
        assertEquals(4, OutboxVersion.next(row = null, current = 3))

    @Test fun pendingChuaGuiLanNao_GiuNguyen() =
        assertEquals(3, OutboxVersion.next(row(SyncState.PENDING), current = 3))

    @Test fun pendingSauLoiMang_CoTheDaToiServer_TangMot() =
        assertEquals(4, OutboxVersion.next(row(SyncState.PENDING, lastError = "NETWORK"), current = 3))

    @Test fun dangSyncing_TangMot_DeDeleteIfSentKhongXoaBanMoi() =
        assertEquals(4, OutboxVersion.next(row(SyncState.SYNCING), current = 3))

    @Test fun failed_TangMot() =
        assertEquals(4, OutboxVersion.next(row(SyncState.FAILED, lastError = "VALIDATION_ERROR"), current = 3))

    @Test fun failedKhongGhiLoi_VanTangMot() =
        // FAILED luôn là bản đã từng gửi ⇒ không giữ nguyên kể cả khi last_error trống
        assertEquals(4, OutboxVersion.next(row(SyncState.FAILED), current = 3))

    @Test fun banGhiMoiVersion1_SuaKhiChuaGui_VanLa1() =
        assertEquals(1, OutboxVersion.next(row(SyncState.PENDING).copy(queuedVersion = 1), current = 1))
}
