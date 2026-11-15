package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Bảng `notifications` — hộp thư thông báo (F38–F41, F60; 06, Mục 6.1). Làm ở giai đoạn Thông báo.
 *
 * Server tạo (R3) ⇒ khóa chính là `uid` do server sinh. App chỉ sở hữu field `is_read`
 * (đổi trong Room, `row_version + 1`, backup qua Outbox `notification`). Mọi field khác luôn lấy theo server.
 * Student chỉ nhận thông báo đã gửi ⇒ không lưu `status`, `scheduled_at`, `created_by_admin`.
 */
@Entity(
    tableName = "notifications",
    indices = [Index(value = ["is_read", "sent_at"])]   // đếm chưa đọc cho badge chuông
)
data class NotificationEntity(
    @PrimaryKey val uid: String,

    /** reminder | quiz | reward | streak | system */
    val type: String,

    val title: String,

    val body: String,

    @ColumnInfo(name = "is_read") val isRead: Boolean = false,

    @ColumnInfo(name = "sent_at") val sentAt: Long? = null,

    @ColumnInfo(name = "created_at") val createdAt: Long,

    /** +1 khi đổi is_read (R11). */
    @ColumnInfo(name = "row_version") val rowVersion: Int = 1
)
