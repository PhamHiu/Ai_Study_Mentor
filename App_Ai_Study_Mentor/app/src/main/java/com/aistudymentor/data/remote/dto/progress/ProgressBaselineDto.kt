package com.aistudymentor.data.remote.dto.progress

import kotlinx.serialization.Serializable

/** Số tổng hợp kỳ lịch trước; không mang nội dung hội thoại hay danh sách ngày vào baseline. */
@Serializable
data class ProgressBaselineDto(
    val totalQuestions: Long,
    val totalAnswers: Long,
    val correctAnswers: Long,
    val totalXp: Long,
    val hasActivity: Boolean
) {
    companion object {
        fun from(summary: ProgressSummaryDto) = ProgressBaselineDto(
            summary.totalQuestions, summary.totalAnswers, summary.correctAnswers, summary.totalXp,
            summary.totalQuestions > 0 || summary.completedAttempts > 0 || summary.totalAnswers > 0 ||
                summary.totalXp != 0L || summary.answerReviewTimeMillis > 0
        )
    }
}
