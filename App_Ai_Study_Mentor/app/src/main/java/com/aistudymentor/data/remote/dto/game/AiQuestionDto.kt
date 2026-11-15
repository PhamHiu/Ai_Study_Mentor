package com.aistudymentor.data.remote.dto.game

import kotlinx.serialization.Serializable

/**
 * 1 câu hỏi do AI sinh — kết quả của `IAiRepository.generateQuestions(...)` (06, Mục 4.1, G3).
 * AI phải trả JSON đúng cấu trúc này; sai cấu trúc ⇒ `IAiRepository` coi là lỗi.
 *
 * CHỐT CHUNG VỚI B: B dùng lớp này khi viết prompt `prompt.questions` + parse JSON của Gemini / OpenAI.
 * Chủ: C (định dạng câu hỏi), B (gọi AI).
 */
@Serializable
data class AiQuestionDto(
    val questionText: String,
    /** `AppConstants.QuestionType.*`: MULTIPLE_CHOICE | FILL_BLANK | SHORT_ANSWER */
    val questionType: String,
    /** Chỉ trắc nghiệm: đúng 4 lựa chọn theo thứ tự A, B, C, D. */
    val options: List<String> = emptyList(),
    /** Trắc nghiệm: chữ cái `A`–`D`. Dạng khác: đáp án chuẩn. */
    val correctAnswer: String,
    /** Đáp án chấp nhận thêm (điền chỗ trống, trả lời ngắn). */
    val acceptedAnswers: List<String> = emptyList(),
    val explanation: String? = null,
    /** `AppConstants.Difficulty`: EASY | MEDIUM | HARD */
    val difficulty: String
)
