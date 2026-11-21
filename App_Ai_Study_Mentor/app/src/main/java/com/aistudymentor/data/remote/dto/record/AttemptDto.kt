package com.aistudymentor.data.remote.dto.record

import kotlinx.serialization.Serializable

/**
 * [Bước 1 — DTO] Phần `data` của loại `attempt` — lượt làm bài + câu trả lời khi backup / tải về (05, Mục 5.3; S0.2).
 * Tên và field GIỐNG HỆT `DTOs/Records/AttemptDto.cs` của server.
 * Chỉ gửi khi bài đã `DONE`; `xp_earned` chỉ ở app, không gửi.
 */
@Serializable
data class AttemptDto(
    val quizUid: String,
    /** `AppConstants.AttemptStatus.DONE` (server từ chối IN_PROGRESS) */
    val status: String,
    val score: Double? = null,
    val isXpRewarded: Boolean = false,
    /** = `uid` của lượt làm bài. */
    val requestId: String,
    /** ISO 8601 UTC */
    val startedAt: String,
    /** ISO 8601 UTC */
    val completedAt: String? = null,
    val answers: List<AnswerDto>
) {
    @Serializable
    data class AnswerDto(
        val questionUid: String,
        val selectedAnswer: String? = null,
        val isCorrect: Boolean,
        val pointsEarned: Double,
        val needRemember: Boolean = false
    )
}
