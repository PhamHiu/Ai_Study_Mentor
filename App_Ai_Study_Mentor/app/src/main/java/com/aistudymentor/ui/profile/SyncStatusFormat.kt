package com.aistudymentor.ui.profile

import androidx.annotation.StringRes
import com.aistudymentor.R
import com.aistudymentor.data.repository.sync.SyncStatus
import com.aistudymentor.utils.AppConstants.ErrorCode

/** Nội dung dòng "Đồng bộ & ngoại tuyến" (D8). Fragment ghép chuỗi từ resource; hàm thuần để test JVM. */
data class SyncRowText(
    @StringRes val valueRes: Int,
    val valueArgs: List<Any> = emptyList(),
    /** Lỗi lượt gần nhất (câu tiếng Việt); null = lượt cuối OK. */
    @StringRes val errorRes: Int?,
    val lastSyncAt: Long?,
    /** Có mục gửi lỗi ⇒ gợi ý bấm "Đồng bộ" để gửi lại (D6). */
    val showRetry: Boolean
)

object SyncStatusFormat {
    fun of(s: SyncStatus): SyncRowText = SyncRowText(
        valueRes = when {
            s.isSyncing -> R.string.pf_sync_running
            s.pending == 0 && s.failed == 0 -> R.string.pf_sync_done
            else -> R.string.pf_sync_summary
        },
        valueArgs = if (!s.isSyncing && (s.pending > 0 || s.failed > 0)) listOf(s.pending, s.failed) else emptyList(),
        errorRes = s.lastError?.let(::errorRes),
        lastSyncAt = s.lastSyncAt,
        showRetry = s.failed > 0
    )

    @StringRes
    private fun errorRes(code: String): Int = when (code) {
        ErrorCode.NETWORK -> R.string.pf_sync_err_network
        ErrorCode.ACCOUNT_LOCKED, ErrorCode.FORBIDDEN -> R.string.pf_sync_err_locked
        ErrorCode.UNAUTHORIZED -> R.string.pf_sync_err_unauthorized
        else -> R.string.pf_sync_err_server
    }
}
