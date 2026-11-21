package com.aistudymentor.data.remote.dto.record

import kotlinx.serialization.Serializable

/**
 * [Bước 1 — DTO] Phần `data` của loại `notification` khi tải về / backup (05, Mục 5.3; S0.2).
 * Tên và field GIỐNG HỆT `DTOs/Records/NotificationDto.cs` của server.
 * Server tạo thông báo; app chỉ gửi lên `isRead` (mọi field khác server sở hữu).
 */
@Serializable
data class NotificationDto(
    /** reminder | quiz | reward | streak | system */
    val type: String,
    val title: String,
    val body: String,
    val isRead: Boolean = false,
    /** ISO 8601 UTC */
    val sentAt: String? = null,
    /** ISO 8601 UTC */
    val createdAt: String
)
