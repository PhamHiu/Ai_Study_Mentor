package com.aistudymentor.data.remote.dto.record

import kotlinx.serialization.Serializable

/**
 * [Bước 1 — DTO] Phần `data` của loại `game` — trọn gói game + quiz + câu hỏi khi backup / tải về (05, Mục 5.3; S0.2).
 * Tên và field GIỐNG HỆT `DTOs/Records/GameBundleDto.cs` của server. Không sửa sau khi tạo (chỉ xóa).
 */
@Serializable
data class GameBundleDto(
    /** `uid` hội thoại nguồn — chỉ có với `PRACTICE`. */
    val conversationUid: String? = null,
    /** `AppConstants.GameMode`: STANDARD | EXAM | PRACTICE */
    val gameMode: String,
    val topic: String? = null,
    /** ISO 8601 UTC */
    val createdAt: String,
    /** 1–3 quiz (màn). */
    val quizzes: List<QuizDto>
) {
    @Serializable
    data class QuizDto(
        val uid: String,
        val title: String? = null,
        val totalPoints: Double,
        val timeLimitMinutes: Int? = null,
        /** `AppConstants.Difficulty`: EASY | MEDIUM | HARD | MIXED */
        val difficultyQuizzes: String,
        val xpReward: Int,
        /** ISO 8601 UTC */
        val createdAt: String,
        val questions: List<QuestionDto>
    )

    @Serializable
    data class QuestionDto(
        val uid: String,
        val questionText: String,
        /** `AppConstants.QuestionType`: MULTIPLE_CHOICE | FILL_BLANK | SHORT_ANSWER */
        val questionType: String,
        val optionA: String? = null,
        val optionB: String? = null,
        val optionC: String? = null,
        val optionD: String? = null,
        val correctAnswer: String,
        val acceptedAnswers: List<String> = emptyList(),
        val explanation: String? = null,
        val difficultyQuestions: String,
        val points: Double,
        val position: Int
    )
}
