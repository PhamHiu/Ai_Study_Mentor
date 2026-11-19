package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.utils.AppConstants
import kotlinx.serialization.Serializable

/**
 * Các DTO dùng cho tầng gọi AI trực tiếp (06, Mục 4.1 — `data/remote/integration/ai/AiDtos.kt`).
 */

/** Yêu cầu gửi tới một nhà cung cấp AI (`GeminiProvider` / `OpenAiProvider`). */
data class AiRequestDto(
    val systemPrompt: String,
    val userPrompt: String,
    val attachmentBytes: ByteArray? = null,
    val attachmentMimeType: String? = null,
    val expectJson: Boolean = true,
    /** Trần số token đầu ra (rút ngắn thời gian chờ); `null` = mặc định của nhà cung cấp. */
    val maxOutputTokens: Int? = null,
    /** Câu hỏi thô (không kèm tóm tắt) — để agent Koog nạp riêng và nén lịch sử. */
    val rawQuestion: String? = null,
    /** Các lượt hội thoại trước (thô) cho agent Koog nén; rỗng ⇒ dùng đường streaming thường. */
    val historyTurns: List<KoogChatClient.ChatTurn> = emptyList(),
    /** `true` ⇒ yêu cầu model DeepSeek KHÔNG "suy nghĩ" trước khi trả lời (nhanh hơn ~28%, đã kiểm 8/8 bài đúng). ChatGPT dự phòng bỏ qua cờ này. */
    val disableThinking: Boolean = false
)

/** Kết quả thô trả về từ nhà cung cấp AI kèm số token để ghi `ai_usage_logs`. */
data class AiResultDto(
    val rawText: String,
    /** `gemini` | `openai` */
    val provider: String,
    val model: String,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0
)

/**
 * Cấu trúc JSON câu trả lời Hỏi đáp AI (F06–F14; 06, Mục 4.1 — quy tắc G3).
 *
 * Khi lưu vào `messages.content`, dùng [toMarkdown] để gộp câu trả lời, các bước giải,
 * khái niệm chính và lỗi thường gặp thành chuỗi Markdown hiển thị bằng Markwon.
 */
@Serializable
data class AiAnswerDto(
    /** Câu trả lời / kết luận chính (hỗ trợ Markdown & LaTeX). */
    val answer: String,
    /** Giải thích từng bước (F10). */
    val steps: List<String> = emptyList(),
    /** Tóm tắt các khái niệm chính (F12). */
    val keyConcepts: List<String> = emptyList(),
    /** Các lỗi học sinh thường mắc phải (F13). */
    val commonMistakes: List<String> = emptyList(),
    /** Gợi ý câu hỏi tìm hiểu thêm / luyện tập tiếp theo (F14). */
    val followUps: List<String> = emptyList(),
    /**
     * Môn học AI tự nhận diện (F08): 1 trong `AppConstants.Subject.*` (MATH, PHYSICS, CIVICS, INFORMATICS...)
     * khi là môn phổ thông, hoặc tên tự do (vd "Lập trình", "Kinh tế vi mô") khi là môn/lĩnh vực đại học —
     * xem `AiPrompts.canonicalSubjectLabel`. `OTHER` chỉ dùng khi không xác định được gì cả.
     */
    val subject: String = AppConstants.Subject.OTHER,
    /** Độ khó AI nhận diện (F08): EASY | MEDIUM | HARD. */
    val difficulty: String = AppConstants.Difficulty.MEDIUM,
    /** Tiêu đề ngắn gọn cho hội thoại (dùng cho câu đầu tiên). */
    val suggestedTitle: String? = null,
    /** Tóm tắt ngắn hội thoại để lưu `conversation_summary`. */
    val summary: String? = null,
    /** App tự gắn (không do AI trả): câu trả lời phong cách Từng bước ⇒ giao diện lộ dần từng bước. */
    val stepMode: Boolean = false
) {
    /** Ghép toàn bộ nội dung giải thích thành Markdown chuẩn để lưu vào `MessageEntity.content` (06, Mục 6.1). */
    fun toMarkdown(): String = buildString {
        append(answer.trim())

        if (steps.isNotEmpty()) {
            append("\n\n")
            steps.forEachIndexed { index, step ->
                val cleanStep = step.trim()
                if (cleanStep.startsWith("**Bước", ignoreCase = true) || cleanStep.startsWith("Bước", ignoreCase = true)) {
                    append(cleanStep)
                } else {
                    append("**Bước ${index + 1}.** $cleanStep")
                }
                if (index < steps.lastIndex) append("\n\n")
            }
        }

        if (keyConcepts.isNotEmpty()) {
            append("\n\n**Khái niệm chính:** ")
            append(keyConcepts.joinToString("; ") { it.trim() })
        }

        if (commonMistakes.isNotEmpty()) {
            append("\n\n**Lỗi thường gặp:** ")
            append(commonMistakes.joinToString("; ") { it.trim() })
        }
    }
}

/**
 * Cấu trúc JSON của 1 câu hỏi do AI sinh ra cho Game / Practice / Exam (F21–F26; 06, Mục 4.1).
 * Sử dụng định dạng chung từ package game để đồng bộ tuyệt đối với nhóm C.
 */
typealias AiQuestionDto = com.aistudymentor.data.remote.dto.game.AiQuestionDto

/** Khung bọc danh sách câu hỏi khi AI trả về JSON object. */
@Serializable
data class AiQuestionListWrapperDto(
    val questions: List<AiQuestionDto> = emptyList()
)

/** Khung bọc kết quả trích xuất văn bản hoặc cải thiện câu trả lời dưới dạng JSON. */
@Serializable
data class AiTextResponseDto(
    val text: String
)
