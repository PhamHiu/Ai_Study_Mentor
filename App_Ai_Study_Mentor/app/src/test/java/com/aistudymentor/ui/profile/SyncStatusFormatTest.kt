package com.aistudymentor.ui.profile

import com.aistudymentor.R
import com.aistudymentor.data.repository.sync.SyncStatus
import com.aistudymentor.utils.AppConstants.ErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A4-M3 — D8 (11 Mục 3.9): trạng thái đồng bộ ⇒ nội dung dòng "Đồng bộ & ngoại tuyến" ở màn Cá nhân. */
class SyncStatusFormatTest {
    private fun status(syncing: Boolean = false, pending: Int = 0, failed: Int = 0, last: Long? = null, error: String? = null) =
        SyncStatus(syncing, pending, failed, last, error)

    @Test fun t08a_dangDongBo() {
        val t = SyncStatusFormat.of(status(syncing = true, pending = 2))
        assertEquals(R.string.pf_sync_running, t.valueRes)
    }

    @Test fun t08b_choVaLoi() {
        val t = SyncStatusFormat.of(status(pending = 3, failed = 1))
        assertEquals(R.string.pf_sync_summary to listOf<Any>(3, 1), t.valueRes to t.valueArgs)
    }

    @Test fun t08c_khongConGi_DaDongBo() {
        val t = SyncStatusFormat.of(status(last = 1000))
        assertEquals(R.string.pf_sync_done, t.valueRes)
        assertEquals(1000L, t.lastSyncAt)
        assertNull(t.errorRes)
    }

    @Test fun t08d_maLoi_RaCauTiengViet() {
        assertEquals(R.string.pf_sync_err_network, SyncStatusFormat.of(status(error = ErrorCode.NETWORK)).errorRes)
        assertEquals(R.string.pf_sync_err_locked, SyncStatusFormat.of(status(error = ErrorCode.ACCOUNT_LOCKED)).errorRes)
        assertEquals(R.string.pf_sync_err_unauthorized, SyncStatusFormat.of(status(error = ErrorCode.UNAUTHORIZED)).errorRes)
        assertEquals("mã lạ ⇒ câu chung", R.string.pf_sync_err_server, SyncStatusFormat.of(status(error = "XYZ")).errorRes)
    }

    @Test fun t09a_coMucLoi_HienThuLai() {
        assertTrue(SyncStatusFormat.of(status(failed = 1)).showRetry)
        assertFalse(SyncStatusFormat.of(status(pending = 5, error = ErrorCode.NETWORK)).showRetry)
    }
}
