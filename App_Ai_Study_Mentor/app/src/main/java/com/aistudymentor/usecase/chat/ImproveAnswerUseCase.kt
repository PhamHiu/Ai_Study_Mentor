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

        // "Chưa hiểu" ở phong cách Từng bước ⇒ giảng kỹ hơn ĐÚNG bước đó; bấm lại nhiều lần ⇒ mỗi lần sâu hơn.
        if (mode.startsWith(MODE_EXPLAIN_STEP_PREFIX)) {
            val rest = mode.removePrefix(MODE_EXPLAIN_STEP_PREFIX)
            val levelMatch = LEVEL_PREFIX.find(rest)
            val level = levelMatch?.groupValues?.get(1)?.toIntOrNull() ?: 1
            val stepText = if (levelMatch != null) rest.substring(levelMatch.range.last + 1) else rest
            val instruction = if (level <= 1) {
                "Học sinh CHƯA HIỂU bước này: «$stepText». Hãy giảng LẠI riêng bước đó dễ hiểu hơn, theo cách của giáo viên Việt Nam: " +
                    "nói rõ bước này làm gì và VÌ SAO; mỗi phép biến đổi viết trên MỘT DÒNG RIÊNG, giải thích từng con số từ đâu ra. " +
                    "Không chép lại nguyên văn lời giải cũ, không mẹo nhớ tối nghĩa, không câu hỏi tu từ, khoảng 80–150 từ."
            } else {
                val previous = parsed.extraExplain.takeIf { it.isNotBlank() }?.take(800)
                "Học sinh VẪN CHƯA HIỂU bước này (lần thứ $level): «$stepText»." +
                    (previous?.let { " Cách giảng trước đó chưa giúp được em: «$it»." } ?: "") +
                    " Hãy giảng CHẬM và CẶN KẼ HƠN NỮA theo cách KHÁC: nhắc lại quy tắc/kiến thức nền cần dùng; chia bước thành các thao tác nhỏ nhất, " +
                    "mỗi thao tác MỘT DÒNG RIÊNG kèm lý do; rồi làm 1 ví dụ số tương tự nhưng đơn giản hơn trước khi quay lại đúng bước của bài. " +
                    "Không lặp lại cách giảng cũ, không mẹo nhớ tối nghĩa, không câu hỏi tu từ, khoảng 150–250 từ."
            }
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
            "Viết PHẦN GIẢI THÍCH BỔ SUNG cho câu trả lời trên, đúng môn và đúng chủ đề của nó: làm rõ bước biến đổi hoặc chỗ học sinh dễ thắc mắc " +
                "bằng lời giảng trực quan, kèm 1 ví dụ cụ thể. Tuyệt đối KHÔNG viết mẹo nhớ tối nghĩa, KHÔNG chép lại lời giải cũ, tối đa khoảng 120 từ."
        private const val INSTRUCTION_SHORTER =
            "Viết lại câu trả lời trên thật xúc tích: chỉ giữ ý chính và kết luận/đáp án, tối đa 5 câu, bỏ phần dài dòng."

        const val MODE_MORE_DETAIL = "MORE_DETAIL"
        const val MODE_SHORTER = "SHORTER"
        /** Prefix cho yêu cầu "Chưa hiểu" một bước: `EXPLAIN_STEP|<mức>|<nội dung bước>` (thiếu mức ⇒ mức 1). */
        const val MODE_EXPLAIN_STEP_PREFIX = "EXPLAIN_STEP|"
        private val LEVEL_PREFIX = Regex("^(\\d+)\\|")

        /** Mã yêu cầu giảng lại 1 bước ở mức [level] (1 = lần đầu, càng lớn càng cặn kẽ). */
        fun explainStepMode(level: Int, stepText: String): String =
            "$MODE_EXPLAIN_STEP_PREFIX${level.coerceAtLeast(1)}|${stepText.take(1500)}"
    }
}
