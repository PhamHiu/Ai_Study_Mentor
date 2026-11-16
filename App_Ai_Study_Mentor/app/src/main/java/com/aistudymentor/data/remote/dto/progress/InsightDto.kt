package com.aistudymentor.data.remote.dto.progress

import kotlinx.serialization.Serializable

/**
 * Nhận xét tiến độ do IAiRepository tạo (06, Mục 3 và 5.2; F32).
 * GetInsightsUseCase phối hợp IProgressRepository và IAiRepository; không gọi AI trong ProgressRepository.
 */
@Serializable
data class InsightDto(
    /** Nội dung nhận xét / gợi ý học tập, có thể ở dạng Markdown. */
    val content: String,
    /** Thời điểm tạo nhận xét, ISO 8601 UTC. Không lưu thêm bảng Room cho DTO này. */
    val generatedAt: String
)
