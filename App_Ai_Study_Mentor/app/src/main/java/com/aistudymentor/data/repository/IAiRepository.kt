package com.aistudymentor.data.repository

import com.aistudymentor.data.remote.dto.progress.InsightDto
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import com.aistudymentor.data.remote.integration.ai.AiQuestionDto
import com.aistudymentor.utils.AppResult

/**
 * [Bước 4 — Interface Repository] Cổng DUY NHẤT gọi AI trong toàn ứng dụng (06, Mục 4.1, 5.1; 09, Mục 3).
 *
 * Phụ trách:
 * - Chặn từ khóa không phù hợp (`abuse.blocked_keywords` — F45)
 * - Kiểm tra giới hạn lượt gọi trong ngày (`quota.chat_per_day`, `quota.game_per_day`)
 * - Nạp cấp học & phong cách giải thích từ hồ sơ học sinh
 * - Gọi `AiGateway` (Gemini ⇒ lỗi chuyển sang OpenAI)
 * - Ghi nhật ký `ai_usage_logs` + xếp hàng `outbox` (`ai_usage`)
 *
 * Người dùng:
 * - B: [ask], [extractText], [improve] (trong `usecase/chat/`)
 * - C: [generateQuestions] (trong `CreateGameUseCase`, `CreatePracticeFromChatUseCase`)
 * - D: [insight] (trong `GetInsightsUseCase`)
 */
interface IAiRepository {

    /**
     * Hỏi đáp bài tập (F06–F14): phân tích môn học & độ khó, trả lời kèm các bước giải,
     * khái niệm chính, lỗi thường gặp và câu hỏi gợi ý tiếp theo.
     *
     * @param question nội dung câu hỏi dạng chữ.
     * @param attachmentPath đường dẫn tệp ảnh/PDF trong bộ nhớ app (nếu có).
     * @param conversationSummary tóm tắt ngữ cảnh của hội thoại (nếu đang hỏi tiếp).
     * @param styleOverride phong cách giải thích người dùng chọn riêng cho câu hỏi này (nếu có).
     */
    suspend fun ask(
        question: String,
        attachmentPath: String? = null,
        conversationSummary: String? = null,
        styleOverride: String? = null
    ): AppResult<AiAnswerDto>

    /**
     * Trích xuất văn bản đề bài từ ảnh / PDF đính kèm (phục vụ kiểm tra câu hỏi trùng — 06, Mục 4.1).
     */
    suspend fun extractText(attachmentPath: String): AppResult<String>

    /**
     * Cải thiện câu trả lời AI trước đó theo yêu cầu ("Giải thích thêm", "Ngắn gọn hơn"... — F11).
     */
    suspend fun improve(originalAnswer: String, instruction: String): AppResult<String>

    /**
     * Nhờ AI sinh [count] câu hỏi (06, Mục 4.1 — `feature` = `game` | `practice`).
     * Dành cho nhóm C (`CreateGameUseCase`, `CreatePracticeFromChatUseCase`).
     */
    suspend fun generateQuestions(
        feature: String,
        topic: String,
        questionType: String,
        difficulty: String,
        count: Int,
        context: String? = null
    ): AppResult<List<AiQuestionDto>>

    /**
     * Sinh danh sách câu hỏi cho Game / Practice / Exam (F21–F26 — cung cấp cho nhóm C & B).
     *
     * @param topic chủ đề bài tập.
     * @param questionTypes danh sách loại câu hỏi (`AppConstants.QuestionType.*`).
     * @param difficulty độ khó (`EASY` | `MEDIUM` | `HARD` | `MIXED`).
     * @param count số lượng câu hỏi cần tạo.
     * @param contextSummary nội dung tóm tắt hội thoại (khi tạo `PRACTICE` từ hội thoại).
     * @param isPractice `true` nếu tạo từ hội thoại (`feature = practice`), `false` nếu tạo game (`feature = game`).
     */
    suspend fun generateQuestions(
        topic: String,
        questionTypes: List<String>,
        difficulty: String,
        count: Int,
        contextSummary: String? = null,
        isPractice: Boolean = false
    ): AppResult<List<AiQuestionDto>>

    /**
     * Phân tích số liệu học tập và đưa ra nhận xét tiến độ (F32 — cung cấp cho nhóm D).
     * Dùng chung quota AI văn bản với chat/enhance (quota.chat_per_day); lỗi giữ AppResult.Error.
     * statsSummary chỉ chứa số liệu tổng hợp; không truyền nội dung tin nhắn hoặc định danh.
     */
    suspend fun insight(statsSummary: String): AppResult<InsightDto>

    /**
     * Đếm số lượt hỏi AI đã dùng hôm nay và giới hạn tối đa trong ngày (hiển thị trên màn Đặt câu hỏi / Home).
     * @return `Pair(usedToday, maxPerDay)`
     */
    suspend fun getChatQuotaStatus(): Pair<Int, Int>
}
