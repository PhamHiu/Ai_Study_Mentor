package com.aistudymentor.usecase.chat

import com.aistudymentor.data.repository.DuplicateConversationMatch
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.NetworkMonitor
import javax.inject.Inject

/**
 * [Bước 7 — UseCase] Kiểm tra câu hỏi đầu của hội thoại có trùng với hội thoại cũ trong
 * `conversation_summary` hay không (06, Mục 5.2 & Mục 9.2 — Tình huống 1; Chủ: B).
 *
 * - Câu hỏi chữ: so khớp trực tiếp với `conversation_summary` trong Room (chạy được cả khi offline).
 * - Câu hỏi chỉ có ảnh/PDF:
 *   - Đang có mạng: gọi AI rút đề chữ trước (`extractTextFromFile`) rồi so với `conversation_summary`.
 *   - Đang mất mạng: bỏ qua bước kiểm tra lúc bấm Gửi; khi có mạng `SyncWorker` sẽ rút chữ và gắn
 *     `duplicate_of_local_id` nếu phát hiện trùng.
 */
class CheckDuplicateQuestionUseCase @Inject constructor(
    private val chatRepository: IChatRepository,
    private val aiRepository: IAiRepository,
    private val networkMonitor: NetworkMonitor
) {
    suspend operator fun invoke(
        conversationLocalId: Long?,
        questionText: String,
        localAttachmentPath: String?
    ): DuplicateConversationMatch? {
        // Chỉ kiểm tra ở câu hỏi ĐẦU TIÊN của hội thoại
        if (conversationLocalId != null && conversationLocalId > 0L) {
            val existingCount = chatRepository.countMessages(conversationLocalId)
            if (existingCount > 0) return null
        }

        val trimmedText = questionText.trim()
        if (trimmedText.isNotEmpty()) {
            return chatRepository.findDuplicateConversation(
                questionText = trimmedText,
                excludeConversationLocalId = conversationLocalId
            )
        }

        // Trường hợp câu đầu chỉ đính kèm ảnh/PDF mà không gõ chữ
        if (!localAttachmentPath.isNullOrBlank() && networkMonitor.isOnlineNow()) {
            val extractResult = aiRepository.extractText(localAttachmentPath)
            if (extractResult is AppResult.Success && extractResult.data.isNotBlank()) {
                return chatRepository.findDuplicateConversation(
                    questionText = extractResult.data,
                    excludeConversationLocalId = conversationLocalId
                )
            }
        }

        return null
    }

    /**
     * Kiểm tra trùng cho tin nhắn đầu kèm ảnh/PDF được soạn lúc offline (dùng cho `SyncWorker` — 06, Mục 9.2).
     * Nếu trùng thì gán `conversations.duplicate_of_local_id` và trả về `true` để dừng gọi AI trả lời.
     */
    suspend fun checkAndMarkOfflineAttachmentDuplicate(
        conversationLocalId: Long,
        localAttachmentPath: String
    ): Boolean {
        val extractResult = aiRepository.extractText(localAttachmentPath)
        if (extractResult is AppResult.Success && extractResult.data.isNotBlank()) {
            val match = chatRepository.findDuplicateConversation(
                questionText = extractResult.data,
                excludeConversationLocalId = conversationLocalId
            )
            if (match != null) {
                chatRepository.setDuplicateOf(conversationLocalId, match.conversation.localId)
                return true
            }
        }
        return false
    }

    /** Người dùng chọn "Mở hội thoại cũ" ⇒ xóa hội thoại nháp nếu có. */
    suspend fun resolveOpenOldConversation(draftConversationLocalId: Long?) {
        if (draftConversationLocalId != null && draftConversationLocalId > 0L) {
            chatRepository.deleteDraftConversation(draftConversationLocalId)
        }
    }

    /** Người dùng chọn "Tiếp tục hội thoại này" ⇒ xóa cờ `duplicate_of_local_id`. */
    suspend fun resolveContinueCurrentConversation(conversationLocalId: Long) {
        if (conversationLocalId > 0L) {
            chatRepository.setDuplicateOf(conversationLocalId, null)
        }
    }
}
