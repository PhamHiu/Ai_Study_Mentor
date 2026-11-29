package com.aistudymentor.data.repository

import com.aistudymentor.data.remote.dto.progress.InsightDto
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import com.aistudymentor.data.remote.integration.ai.AiQuestionDto
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult

/**
 * [Bước 4 — Interface Repository] Cổng DUY NHẤT gọi AI trong toàn ứng dụng (06, Mục 4.1, 5.1; 09, Mục 3).
 *
 * Phụ trách:
 * - Chặn từ khóa không phù hợp (`abuse.blocked_keywords` — F45)
 * - Kiểm tra giới hạn lượt gọi trong ngày (`quota.chat_per_day`, `quota.game_per_day`)
 * - Nạp cấp học & phong cách giải thích từ hồ sơ học sinh
 * - Gọi `AiGateway` ⇒ server (`POST /api/v1/ai/chat`; server chọn model, chuyển dự phòng, ghi log)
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
        styleOverride: String? = null,
        /** Khác `null` ⇒ nhận câu trả lời theo luồng: gọi với từng đoạn chữ mới (streaming). */
        onDelta: (suspend (String) -> Unit)? = null,
        /** Gọi khi một bậc AI lỗi giữa chừng và chuyển sang bậc kế ⇒ giao diện bỏ phần chữ đã nhận để nhận lại từ đầu. */
        onRestart: (suspend () -> Unit)? = null,
        /** Ghi chú trình bày theo loại câu hỏi (AnswerStylePolicy); `null` ⇒ không thêm hướng dẫn. */
        answerPolicyNote: String? = null,
        /**
         * Không còn tác dụng từ khi AI đi qua server (server chọn model theo vị trí AI; trước đây: khóa "AI số 3"
         * `DEEPSEEK_KEY_CONTENT`). Giữ tham số để nơi gọi không phải đổi.
         */
        useContentModel: Boolean = false
    ): AppResult<AiAnswerDto>

    /**
     * Trích xuất văn bản đề bài từ ảnh / PDF đính kèm (phục vụ kiểm tra câu hỏi trùng — 06, Mục 4.1).
     */
    suspend fun extractText(attachmentPath: String): AppResult<String>

    /** Gợi ý tên chủ đề ngắn (3–6 từ) từ [transcript] cả hội thoại. Không tính vào hạn mức hỏi AI. */
    suspend fun suggestTitle(transcript: String): AppResult<String>

    /** Rút 2–4 trọng tâm luyện tập cụ thể từ [transcript] hội thoại (mỗi mục 4–10 từ) để người học chọn. Không tính hạn mức. */
    suspend fun suggestPracticeFocus(transcript: String): AppResult<List<String>>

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
    /**
     * Sinh NHIỀU bộ câu hỏi (mỗi độ khó trong [difficulties] 1 bộ [countEach] câu) — game Standard 3 màn.
     * Bản thật: mọi lô của mọi bộ gọi AI SONG SONG; kiểm hạn mức 1 lần, ghi 1 lượt cho cả game; 1 bộ lỗi ⇒ lỗi cả, không trừ lượt.
     * Thân mặc định (cho bản giả lập / test): gọi lần lượt từng độ khó.
     */
    suspend fun generateQuestionSets(
        topic: String,
        questionType: String,
        difficulties: List<String>,
        countEach: Int
    ): AppResult<Map<String, List<AiQuestionDto>>> {
        val sets = LinkedHashMap<String, List<AiQuestionDto>>()
        for (difficulty in difficulties) {
            when (val r = generateQuestions(AppConstants.AiFeature.GAME, topic, questionType, difficulty, countEach)) {
                is AppResult.Success -> sets[difficulty] = r.data
                is AppResult.Error -> return r
            }
        }
        return AppResult.Success(sets)
    }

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

    /** Đọc chữ trong ảnh TRÊN MÁY (ML Kit, không tốn lượt AI) theo hệ chữ [ocr]. Rỗng nếu ảnh không có chữ đọc được / hệ chữ chưa hỗ trợ. */
    suspend fun recognizeText(imagePath: String, ocr: com.aistudymentor.utils.TranslateLanguage.Ocr = com.aistudymentor.utils.TranslateLanguage.Ocr.LATIN): String

    /**
     * Dịch [text] từ [from] sang [to] (một trong hai luôn là tiếng Việt). Thang bậc: AI (Gemini → model nhẹ → dự phòng) → ML Kit Translate
     * trên máy. Không tính vào hạn mức hỏi AI. [TranslationOutput.onDevice] = true khi phải dùng bản dịch trên máy.
     */
    suspend fun translateText(
        text: String,
        from: com.aistudymentor.utils.TranslateLanguage,
        to: com.aistudymentor.utils.TranslateLanguage
    ): AppResult<TranslationOutput>

    /** Nhờ AI NHÌN ẢNH rồi đọc + dịch từ [from] sang [to] (chữ viết tay / hệ chữ ML Kit chưa đọc được như Nga, Thái). */
    suspend fun translateImage(
        imagePath: String,
        from: com.aistudymentor.utils.TranslateLanguage,
        to: com.aistudymentor.utils.TranslateLanguage
    ): AppResult<TranslationOutput>

    /**
     * Đếm số lượt hỏi AI đã dùng hôm nay và giới hạn tối đa trong ngày (hiển thị trên màn Đặt câu hỏi / Home).
     * @return `Pair(usedToday, maxPerDay)`
     */
    suspend fun getChatQuotaStatus(): Pair<Int, Int>

    /** `true` khi đã có khóa tạo ảnh (cấu hình server, bản debug thêm `local.properties`); `false` ⇒ không nhận yêu cầu tạo ảnh. */
    suspend fun canGenerateImage(): Boolean = false

    /** Tạo ảnh minh họa từ [prompt] bằng model ảnh riêng; trả URL ảnh hoặc lỗi. */
    suspend fun generateImage(prompt: String): AppResult<String> =
        AppResult.Error(com.aistudymentor.utils.AppConstants.ErrorCode.AI_UNAVAILABLE, "Chưa hỗ trợ tạo ảnh.")
}

data class TranslationOutput(
    /** Văn bản gốc đọc được (có thể rỗng khi AI nhìn ảnh và chỉ trả bản dịch). */
    val original: String,
    val translated: String,
    /** `true` = bản dịch của ML Kit trên máy (chất lượng thấp hơn AI). */
    val onDevice: Boolean = false
)
