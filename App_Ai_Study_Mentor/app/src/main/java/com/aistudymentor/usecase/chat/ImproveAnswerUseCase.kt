package com.aistudymentor.usecase.chat

import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.repository.ChatRepositoryImpl
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/**
 * [Bước 7 — UseCase] Cải thiện câu trả lời AI: "Giải thích thêm" (`MORE_DETAIL`) hoặc
 * "Ngắn gọn hơn" (`SHORTER`) (F11; 06, Mục 5.2; Chủ: B).
 *
 * Không cộng thêm XP cho thao tác cải thiện câu trả lời.
 */
class ImproveAnswerUseCase @Inject constructor(
    private val chatRepository: IChatRepository,
    private val aiRepository: IAiRepository
) {
    suspend operator fun invoke(
        aiMessageLocalId: Long,
        mode: String
    ): AppResult<MessageEntity> {
        val existingMsg = chatRepository.getMessage(aiMessageLocalId)
            ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy câu trả lời cần cải thiện.")

        val parsed = ChatRepositoryImpl.parseStructuredAiMessage(existingMsg.content)
        val sourceText = parsed.stepsMarkdown.ifBlank { existingMsg.content }

        // "Chưa hiểu" ở phong cách Từng bước ⇒ giảng kỹ hơn ĐÚNG bước đó (thêm vào hộp "Giải thích thêm").
        if (mode.startsWith(MODE_EXPLAIN_STEP_PREFIX)) {
            val stepText = mode.removePrefix(MODE_EXPLAIN_STEP_PREFIX)
            val instruction = "Học sinh CHƯA HIỂU bước này: «$stepText». Hãy giải thích LẠI riêng bước đó thật chậm, dễ hiểu: " +
                "nói rõ vì sao làm vậy, kèm một ví dụ cụ thể hoặc cách ghi nhớ. Chỉ viết phần giải thích bổ sung, KHÔNG chép lại lời giải, tối đa ~150 từ."
            return when (val r = aiRepository.improve(originalAnswer = sourceText, instruction = instruction)) {
                is AppResult.Success -> chatRepository.saveImprovedAnswer(aiMessageLocalId, r.data, appendAsExtra = true)
                is AppResult.Error -> r
            }
        }

        val isMoreDetail = mode == MODE_MORE_DETAIL

        // Gửi cho AI yêu cầu bằng tiếng Việt rõ ràng (trước đây gửi nguyên mã "MORE_DETAIL" / "SHORTER")
        val instruction = if (isMoreDetail) INSTRUCTION_MORE_DETAIL else INSTRUCTION_SHORTER

        return when (val result = aiRepository.improve(originalAnswer = sourceText, instruction = instruction)) {
            is AppResult.Success -> chatRepository.saveImprovedAnswer(
                aiMessageLocalId = aiMessageLocalId,
                improvedMarkdown = result.data,
                appendAsExtra = isMoreDetail
            )
            is AppResult.Error -> result
        }
    }

    companion object {
        private const val INSTRUCTION_MORE_DETAIL =
            "Viết PHẦN GIẢI THÍCH BỔ SUNG cho câu trả lời trên, đúng môn và đúng chủ đề của nó: làm rõ chỗ học sinh dễ thắc mắc, " +
                "thêm 1 ví dụ minh họa hoặc mẹo ghi nhớ. KHÔNG chép lại lời giải cũ, chỉ viết phần bổ sung, tối đa khoảng 150 từ."
        private const val INSTRUCTION_SHORTER =
            "Viết lại câu trả lời trên thật xúc tích: chỉ giữ ý chính và kết luận/đáp án, tối đa 5 câu, bỏ phần dài dòng."

        const val MODE_MORE_DETAIL = "MORE_DETAIL"
        const val MODE_SHORTER = "SHORTER"
        /** Prefix cho yêu cầu "Chưa hiểu" một bước: `EXPLAIN_STEP|<nội dung bước>`. */
        const val MODE_EXPLAIN_STEP_PREFIX = "EXPLAIN_STEP|"
    }
}
