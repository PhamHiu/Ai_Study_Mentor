package com.aistudymentor.usecase.chat

import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import kotlinx.coroutines.CancellationException
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.NetworkMonitor
import javax.inject.Inject

/**
 * [Bước 7 — UseCase] Bước 2 của luồng Hỏi AI: lấy câu trả lời từ AI cho tin nhắn `user` đang ở
 * trạng thái `RECEIVED`, lưu tin nhắn `ai`, cập nhật `conversation_summary` và cộng **+5 XP**
 * trong 1 transaction Room (F08–F10, F12–F14, F33; 06, Mục 5.2 & Mục 9.2; Chủ: B).
 *
 * Xử lý đầy đủ Tình huống 2 (Mất mạng giữa chừng — 06, Mục 9.2):
 * - Nếu lúc bấm Gửi không có mạng (hoặc người dùng bật chế độ mô phỏng Offline): giữ `request_state = RECEIVED`
 *   và hẹn `SyncWorker` chạy khi có mạng.
 * - Nếu đang gọi AI (`PROCESSING`) mà đứt mạng (`ErrorCode.NETWORK`): trả `request_state` về lại `RECEIVED`
 *   và hẹn `SyncWorker` tự gửi lại khi có mạng.
 * - Nếu lỗi nghiệp vụ (`QUOTA_EXCEEDED`, `VALIDATION_ERROR`, `AI_UNAVAILABLE`): đánh dấu `FAILED`.
 */
class GetAiAnswerUseCase @Inject constructor(
    private val chatRepository: IChatRepository,
    private val aiRepository: IAiRepository,
    private val networkMonitor: NetworkMonitor
) {
    suspend operator fun invoke(
        userMessageLocalId: Long,
        styleOverride: String? = null,
        forceOffline: Boolean = false
    ): AppResult<MessageEntity> {
        val userMsg = chatRepository.getMessage(userMessageLocalId)
            ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy câu hỏi cần trả lời.")

        // Đã trả lời rồi thì không gọi lại
        if (userMsg.requestState == AppConstants.RequestState.COMPLETED) {
            return AppResult.Success(userMsg)
        }

        // Trường hợp mất mạng: giữ trạng thái RECEIVED và hẹn SyncWorker chạy khi có mạng
        if (forceOffline || !networkMonitor.isOnlineNow()) {
            chatRepository.updateRequestState(
                messageLocalId = userMsg.localId,
                requestState = AppConstants.RequestState.RECEIVED,
                scheduleSync = true
            )
            return AppResult.Error(
                AppConstants.ErrorCode.NETWORK,
                "Bạn đang ngoại tuyến. Câu hỏi đã được lưu trên máy và sẽ tự động gửi khi có mạng."
            )
        }

        // Đánh dấu PROCESSING trước khi xử lý
        chatRepository.updateRequestState(
            messageLocalId = userMsg.localId,
            requestState = AppConstants.RequestState.PROCESSING,
            scheduleSync = false
        )

        // Semantic Caching (Cosine Similarity >= 85%): nếu không kèm ảnh/PDF và câu hỏi trùng ngữ nghĩa >= 85%
        // với câu đã có lời giải trong Room thì trả về ngay lập tức (0ms, không tốn lượt gọi API)
        if (userMsg.localAttachmentUri.isNullOrBlank()) {
            val cachedAnswer = chatRepository.findSemanticCachedAnswer(
                questionText = userMsg.content,
                excludeConversationLocalId = userMsg.conversationLocalId
            )
            if (cachedAnswer != null) {
                return saveAnswer(
                    userMessageLocalId = userMsg.localId,
                    aiAnswer = cachedAnswer
                )
            }
        }

        val currentSummary = chatRepository.getSummary(userMsg.conversationLocalId)
        val aiResult = aiRepository.ask(
            question = userMsg.content,
            attachmentPath = userMsg.localAttachmentUri,
            conversationSummary = currentSummary,
            styleOverride = styleOverride
        )

        return when (aiResult) {
            is AppResult.Success -> {
                saveAnswer(
                    userMessageLocalId = userMsg.localId,
                    aiAnswer = aiResult.data
                )
            }
            is AppResult.Error -> {
                if (aiResult.code == AppConstants.ErrorCode.NETWORK) {
                    // Đứt mạng giữa chừng ⇒ đưa về lại RECEIVED + hẹn SyncWorker (06, Mục 9.2)
                    chatRepository.updateRequestState(
                        messageLocalId = userMsg.localId,
                        requestState = AppConstants.RequestState.RECEIVED,
                        scheduleSync = true
                    )
                } else {
                    chatRepository.updateRequestState(
                        messageLocalId = userMsg.localId,
                        requestState = AppConstants.RequestState.FAILED,
                        scheduleSync = false
                    )
                }
                aiResult
            }
        }
    }

    /** Dùng chung cho cache và mạng; lỗi lưu không để UI kẹt ở trạng thái đang trả lời. */
    internal suspend fun saveAnswer(userMessageLocalId: Long, aiAnswer: AiAnswerDto): AppResult<MessageEntity> {
        val result = chatRepository.saveAiAnswerAndRewardXp(userMessageLocalId, aiAnswer)
        if (result is AppResult.Error) {
            try {
                // Repository chỉ đổi trạng thái nếu câu hỏi chưa hoàn tất, trong transaction.
                chatRepository.updateRequestState(userMessageLocalId, AppConstants.RequestState.FAILED)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Giữ lỗi lưu gốc nếu Room vẫn chưa ghi được. */ }
        }
        return result
    }
}
