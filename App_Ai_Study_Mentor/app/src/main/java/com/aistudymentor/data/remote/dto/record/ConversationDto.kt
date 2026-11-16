package com.aistudymentor.data.remote.dto.record

import kotlinx.serialization.Serializable

/**
 * [Bước 1 — DTO] Phần `data` của loại `conversation` (kèm `summary`) khi backup / tải về (05, Mục 5.3, 5.4).
 */
@Serializable
data class ConversationDto(
    val title: String? = null,
    val subject: String? = null,
    val isFavorite: Boolean = false,
    val summary: String? = null,
    /** ISO 8601 UTC */
    val createdAt: String,
    /** ISO 8601 UTC */
    val updatedAt: String
)
