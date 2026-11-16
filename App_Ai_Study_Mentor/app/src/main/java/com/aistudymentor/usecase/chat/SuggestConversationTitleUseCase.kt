package com.aistudymentor.usecase.chat

import com.aistudymentor.data.repository.ChatRepositoryImpl
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Nút "AI gợi ý tên" trong hộp đổi tên chủ đề: nhờ AI tóm 3–6 từ từ CẢ hội thoại (các câu hỏi + phần mở đầu lời giải),
 * không chỉ câu cuối. Người dùng vẫn sửa tự do rồi mới lưu; hàm này không tự lưu gì.
 */
class SuggestConversationTitleUseCase @Inject constructor(
    private val chatRepository: IChatRepository,
    private val aiRepository: IAiRepository
) {
    suspend operator fun invoke(conversationLocalId: Long): AppResult<String> {
        val messages = chatRepository.observeMessages(conversationLocalId).first()
            .filterNot { ChatRepositoryImpl.isGuardMessage(it.content) }
        val transcript = buildString {
            for (m in messages.takeLast(12)) {
                if (m.sender == ChatRepositoryImpl.SENDER_USER) {
                    if (m.content != ChatRepositoryImpl.ATTACHMENT_ONLY_QUESTION) appendLine("Học sinh hỏi: ${m.content.trim().take(200)}")
                } else {
                    val parsed = ChatRepositoryImpl.parseStructuredAiMessage(m.content)
                    val head = parsed.summary.removePrefix("Đề bài:").trim().ifBlank { parsed.stepsMarkdown.trim().take(160) }
                    if (head.isNotBlank()) appendLine("Nội dung đã giải: ${head.take(160)}")
                }
            }
        }.trim()
        if (transcript.isBlank()) return AppResult.Error(
            code = com.aistudymentor.utils.AppConstants.ErrorCode.VALIDATION,
            message = "Chưa có nội dung để gợi ý tên."
        )
        return aiRepository.suggestTitle(transcript.take(1800))
    }
}
