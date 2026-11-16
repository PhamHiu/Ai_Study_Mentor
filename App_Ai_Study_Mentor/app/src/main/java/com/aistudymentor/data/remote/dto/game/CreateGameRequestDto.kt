package com.aistudymentor.data.remote.dto.game

import kotlinx.serialization.Serializable

/**
 * [Bước 1 — DTO] Yêu cầu tạo game từ popup "Tạo trò chơi mới" (F21, F22; 06, Mục 9.3).
 * Là đầu vào của `CreateGameUseCase` (giai đoạn demo không gửi lên server). Chủ: C.
 */
@Serializable
data class CreateGameRequestDto(
    /** `AppConstants.GameMode.STANDARD` | `EXAM` (Practice tạo từ hội thoại, không qua popup này). */
    val gameMode: String,
    val topic: String,
    /** `AppConstants.QuestionType.*` hoặc [TYPE_MIXED] (chỉ EXAM). */
    val questionType: String,
    /** Chỉ EXAM: số câu (1 – `game.max_questions`). STANDARD luôn 3 màn × 10 câu. */
    val questionCount: Int? = null,
    /** Chỉ EXAM: thời gian làm bài (phút). */
    val timeLimitMinutes: Int? = null
) {
    companion object {
        /** Loại câu hỏi "Trộn": AI trộn trắc nghiệm, điền chỗ trống, trả lời ngắn. */
        const val TYPE_MIXED = "MIXED"
    }
}
