package com.aistudymentor.data.repository

import com.aistudymentor.data.local.entity.NotificationEntity
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow

/** Thông báo Admin gửi (F38–F41) — đọc Room; đồng bộ qua `NotificationSyncHandler`. */
interface INotificationRepository {
    /** Mới nhất trước (`sent_at`). */
    fun observeNotifications(): Flow<List<NotificationEntity>>

    /** Số thông báo chưa đọc (chuông trên Home). */
    fun observeUnreadCount(): Flow<Int>

    /** Đánh dấu đã đọc: `is_read` + `row_version` (D2) + Outbox trong 1 transaction rồi hẹn đồng bộ. Đã đọc rồi ⇒ không làm gì. */
    suspend fun markRead(uid: String): AppResult<Unit>
}
