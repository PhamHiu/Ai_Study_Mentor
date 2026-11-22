package com.aistudymentor.data.repository.sync

/**
 * D8 (11 Mục 3.9) — trạng thái đồng bộ cả lượt cho Home / Cá nhân.
 * @param pending số dòng Outbox `PENDING` + `SYNCING` · @param failed số dòng `FAILED` (cần "Thử lại")
 * @param lastSyncAt lần đồng bộ thành công cuối (epoch millis) · @param lastError mã lỗi lượt gần nhất (`AppConstants.ErrorCode`), null = lượt cuối OK
 */
data class SyncStatus(
    val isSyncing: Boolean,
    val pending: Int,
    val failed: Int,
    val lastSyncAt: Long?,
    val lastError: String?
)
