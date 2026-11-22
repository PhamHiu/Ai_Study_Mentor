package com.aistudymentor.data.local.dao

import com.aistudymentor.data.local.entity.OutboxEntity
import com.aistudymentor.utils.AppConstants

/**
 * Luật D2 — "gộp version khi chưa gửi" (11, Mục 3.2). Hàm thuần, không đụng Room.
 *
 * | Dòng Outbox của bản ghi                                        | `row_version` mới |
 * |----------------------------------------------------------------|-------------------|
 * | Không có · đang SYNCING · FAILED · `last_error ≠ null`         | **+1**            |
 * | PENDING và `last_error = null` (bản hiện tại chưa gửi lần nào) | **giữ nguyên**    |
 *
 * Kết quả: cả đợt sửa offline chỉ tạo **1 version mới** ⇒ "bản lên server trước thắng"; máy thua nhận lại bản thắng nhờ D1.
 * SYNCING phải +1 để `deleteIfSent(versionĐãGửi)` không xóa mất bản sửa mới.
 */
object OutboxVersion {
    fun next(row: OutboxEntity?, current: Int): Int {
        val unsent = row != null && row.status == AppConstants.SyncState.PENDING && row.lastError == null
        return if (unsent) current else Math.addExact(current, 1)
    }
}
