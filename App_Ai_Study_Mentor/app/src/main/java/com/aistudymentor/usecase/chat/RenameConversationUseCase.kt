package com.aistudymentor.usecase.chat

import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.ConversationTopic
import javax.inject.Inject

/**
 * [Bước 7 — UseCase] Người dùng sửa tên chủ đề của hội thoại (F16; 06, Mục 5.2; Chủ: B).
 *
 * Luật nghiệp vụ nằm Ở ĐÂY: tên không rỗng, tối đa [ConversationTopic.MAX_TITLE_LENGTH] ký tự, và không được chứa
 * từ ngữ bị chặn (cùng bộ lọc F45 với câu hỏi). Đạt ⇒ Repository ghi Room + khoá tên để AI không ghi đè về sau.
 */
class RenameConversationUseCase @Inject constructor(
    private val chatRepository: IChatRepository
) {
    suspend operator fun invoke(conversationLocalId: Long, newTitle: String): AppResult<String> {
        val title = ConversationTopic.normalizeUserTitle(newTitle)
            ?: return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Tên chủ đề không được để trống.")
        if (AskQuestionUseCase.containsBlockedContent(title)) {
            return AppResult.Error(
                AppConstants.ErrorCode.VALIDATION,
                "Tên chủ đề có từ ngữ không phù hợp với môi trường học tập. Hãy chọn tên khác."
            )
        }
        return chatRepository.renameConversation(conversationLocalId, title)
    }
}
