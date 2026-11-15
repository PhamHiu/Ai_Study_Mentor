package com.aistudymentor.data.repository

import com.aistudymentor.data.remote.dto.game.AiQuestionDto
import com.aistudymentor.utils.AppResult

/**
 * Cổng DUY NHẤT gọi AI (06, Mục 4.1). CHỦ: B.
 *
 * ⚠ BẢN TẠM DO C VIẾT — chỉ có hàm C cần (theo `09`, Mục 3: B chốt chữ ký, người khác dùng bản giả khi chờ).
 * Khi B đẩy `IAiRepository` thật lên: GIỮ bản của B, chỉ cần bản đó có hàm [generateQuestions] đúng chữ ký dưới đây
 * (hoặc báo C sửa chỗ gọi trong `CreateGameUseCase`, `CreatePracticeFromChatUseCase`).
 */
interface IAiRepository {

    /**
     * Nhờ AI sinh [count] câu hỏi (06, Mục 4.1 — `feature` = `game` | `practice`).
     * B lo: chặn nội dung xấu, quota `quota.game_per_day`, prompt `prompt.questions`, Gemini (lỗi ⇒ OpenAI), ghi `ai_usage_logs`.
     *
     * @param feature `AppConstants.AiFeature.GAME` | `PRACTICE`
     * @param questionType `AppConstants.QuestionType.*` hoặc `"MIXED"` (trộn 3 loại)
     * @param difficulty `AppConstants.Difficulty.*` (`MIXED` = AI trộn Dễ / Trung bình / Khó)
     * @param context ngữ cảnh thêm, vd tóm tắt hội thoại khi tạo Practice
     * @return lỗi `QUOTA_EXCEEDED` | `AI_UNAVAILABLE` | `NETWORK` | `VALIDATION_ERROR` qua [AppResult.Error]
     */
    suspend fun generateQuestions(
        feature: String,
        topic: String,
        questionType: String,
        difficulty: String,
        count: Int,
        context: String? = null
    ): AppResult<List<AiQuestionDto>>
}
