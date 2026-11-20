package com.aistudymentor.usecase.chat

import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.repository.ChatRepositoryImpl
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ngữ cảnh hội thoại gửi kèm câu hỏi: tóm tắt sẵn có + [WINDOW] lượt gần nhất của CHÍNH hội thoại này.
 * Chỉ đọc tin nhắn đã lưu, không thêm bảng Database.
 */
@Singleton
class ConversationMemoryManager @Inject constructor(
    private val chatRepository: IChatRepository
) {
    /** Tóm tắt + cửa sổ lượt gần nhất; `null` nếu hội thoại chưa có gì để gửi kèm. */
    suspend fun buildContext(userMsg: MessageEntity, baseSummary: String?): String? {
        val window = chatRepository.observeMessages(userMsg.conversationLocalId).first()
            .filterNot { ChatRepositoryImpl.isGuardMessage(it.content) }
            .filter { it.localId != userMsg.localId && it.createdAt < userMsg.createdAt }
            .takeLast(WINDOW)
        val parts = mutableListOf<String>()
        baseSummary?.takeIf { it.isNotBlank() }?.let { parts += it }
        if (window.isNotEmpty()) parts += "[Các lượt gần nhất của CHÍNH hội thoại này]\n" + render(window)
        return parts.joinToString("\n\n").ifBlank { null }
    }

    private fun render(list: List<MessageEntity>): String = buildString {
        for (m in list) {
            if (m.sender == ChatRepositoryImpl.SENDER_USER) {
                if (m.content != ChatRepositoryImpl.ATTACHMENT_ONLY_QUESTION) appendLine("Học sinh: ${m.content.trim().take(240)}")
                else appendLine("Học sinh: (gửi kèm ảnh / tệp)")
            } else {
                val parsed = ChatRepositoryImpl.parseStructuredAiMessage(m.content)
                appendLine("Trợ lý: ${parsed.stepsMarkdown.trim().replace(Regex("\\s+"), " ").take(320)}")
            }
        }
    }.trim()

    private companion object {
        const val WINDOW = 6
    }
}
