package com.aistudymentor.data.remote.dto.record

import kotlinx.serialization.Serializable

/**
 * [Bước 1 — DTO] Phần `data` của loại `feedback` khi backup / tải về (06, Mục 10; 05, Mục 5.3).
 * Tên và field GIỐNG HỆT DTO của server. `uid`, `rowVersion` nằm ở khung `SyncChangeDto` / `SyncItemDto`.
 *
 * Giai đoạn demo chưa dùng (chưa đồng bộ) — `FeedbackSyncHandler` dùng ở giai đoạn Đồng bộ.
 */
@Serializable
data class FeedbackDto(
    /** `AppConstants.FeedbackCategory`: suggestion | bug | feature | ai_answer */
    val category: String,
    val content: String,
    /** Server sở hữu: new | processing | done */
    val status: String = "new",
    /** Server sở hữu: ghi chú của Admin */
    val adminNote: String? = null,
    /** ISO 8601 UTC */
    val createdAt: String
)
