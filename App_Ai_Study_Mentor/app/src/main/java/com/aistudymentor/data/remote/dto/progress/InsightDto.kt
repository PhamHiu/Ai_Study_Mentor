package com.aistudymentor.data.remote.dto.progress

import kotlinx.serialization.Serializable

/**
 * Nhận xét tiến độ học tập do AI phân tích (F32; 06, Mục 4.1).
 * Do `IAiRepository.insight` sinh ra và `GetInsightsUseCase` (nhóm D) sử dụng.
 */
@Serializable
data class InsightDto(
    /** Tổng quan tình hình học tập. */
    val summary: String,
    /** Điểm mạnh nổi bật. */
    val strengths: List<String> = emptyList(),
    /** Chủ đề / kỹ năng còn yếu cần củng cố. */
    val weakAreas: List<String> = emptyList(),
    /** Gợi ý hành động cụ thể tiếp theo. */
    val recommendations: List<String> = emptyList()
)
