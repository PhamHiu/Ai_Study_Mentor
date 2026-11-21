package com.aistudymentor.data.remote.dto.record

import kotlinx.serialization.Serializable

/**
 * [Bước 1 — DTO] Phần `data` của loại `ai_usage` khi backup / tải về (06, Mục 4.1, 6.1; 05, Mục 5.3).
 * Tên và field giống hệt DTO của server. Không có `costUsd` (server tự tính khi nhận backup).
 */
@Serializable
data class AiUsageLogDto(
    /** `AppConstants.AiFeature`: chat | image_extract | enhance | game | practice | insight */
    val feature: String,
    /** Chuỗi `ai.<vị trí>_provider` đang dùng (vd deepseek, vilao) — server tra cặp provider + model trong `ai_models`. */
    val provider: String,
    val model: String,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    /** success | error */
    val status: String,
    val errorMessage: String? = null,
    /** ISO 8601 UTC */
    val createdAt: String
)
