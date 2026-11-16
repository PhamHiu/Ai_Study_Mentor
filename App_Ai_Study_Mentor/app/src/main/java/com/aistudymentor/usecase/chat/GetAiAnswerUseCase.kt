package com.aistudymentor.usecase.chat

import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.repository.ChatRepositoryImpl
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.ChitChatResponder
import com.aistudymentor.utils.ConversationTopic
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.NetworkMonitor
import kotlinx.coroutines.flow.first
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
    private val networkMonitor: NetworkMonitor,
    private val profileDao: com.aistudymentor.data.local.dao.ProfileDao,
    private val streamBus: AiStreamBus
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

        // Chào hỏi / cảm thán / cảm ơn ngắn ⇒ trả lời NGAY trên máy (chạy cả khi offline), không gọi AI, không +XP, không trừ hạn mức.
        if (userMsg.localAttachmentUri.isNullOrBlank()) {
            val firstName = profileDao.get()?.displayName?.trim()?.split(Regex("\\s+"))?.lastOrNull()
            val local = ChitChatResponder.respond(userMsg.content, firstName, (userMsg.createdAt / 1000L).toInt())
            if (local != null) {
                return chatRepository.saveAiAnswerAndRewardXp(
                    userMessageLocalId = userMsg.localId,
                    aiAnswer = AiAnswerDto(
                        answer = local,
                        subject = AppConstants.Subject.OTHER,
                        difficulty = AppConstants.Difficulty.EASY,
                        suggestedTitle = ConversationTopic.TITLE_CHITCHAT,
                        summary = "Trò chuyện"
                    ),
                    rewardXp = false
                )
            }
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
            val similar = chatRepository.findSimilarAnswered(userMsg.content)
            if (similar != null && similar.numbersMatch) {
                var reuse = similar.similarity >= ChatRepositoryImpl.SIMILAR_REUSE_NOW
                // Chỉ nhờ AI xác nhận ca GẦN GIỐNG (>= 0.75) và chờ tối đa 2,5s: quá thời gian / lỗi ⇒ coi như khác, hỏi AI chính.
                if (!reuse && similar.similarity >= JUDGE_MIN_SIMILARITY && networkMonitor.isOnlineNow()) {
                    // Ca mập mờ: hỏi AI 1 lệnh cực ngắn "cùng ý không?" (vài chục token) thay vì giải lại cả bài.
                    val judgedResult = kotlinx.coroutines.withTimeoutOrNull(JUDGE_TIMEOUT_MS) {
                        aiRepository.judgeSameQuestion(userMsg.content, similar.question)
                    }
                    when (val judged = judgedResult ?: AppResult.Error(AppConstants.ErrorCode.NETWORK, "timeout")) {
                        is AppResult.Success -> when (judged.data) {
                            "SAME" -> reuse = true
                            else -> Unit
                        }
                        is AppResult.Error -> Unit
                    }
                }
                // Mỗi phong cách có cách trả lời khác nhau ⇒ chỉ tái dùng đáp án cũ khi cùng phong cách người học đang chọn.
                val wantedStyle = styleOverride ?: profileDao.get()?.explanationStyle
                if (reuse && inferStyle(similar.answer.answer) != normalizeStyle(wantedStyle)) reuse = false
                if (reuse) {
                    val sameConversation = similar.conversationLocalId == userMsg.conversationLocalId
                    val reused = if (sameConversation) {
                        similar.answer.copy(answer = REPEAT_NOTE + "\n\n" + similar.answer.answer)
                    } else similar.answer
                    return chatRepository.saveAiAnswerAndRewardXp(
                        userMessageLocalId = userMsg.localId,
                        aiAnswer = reused
                    )
                }
            }
        }

        // Ngữ cảnh = tóm tắt + vài lượt gần nhất của CHÍNH hội thoại này (không đọc các hội thoại khác).
        val baseSummary = chatRepository.getSummary(userMsg.conversationLocalId)
        val history = buildConversationHistory(userMsg)
        val currentSummary = listOfNotNull(baseSummary?.takeIf { it.isNotBlank() }, history)
            .joinToString("\n\n").ifBlank { null }
        // Nhận chữ theo luồng: hiện ngay trên màn hình, lưu Room 1 lần khi AI nói xong.
        streamBus.begin(userMsg.conversationLocalId, userMsg.localId)
        val aiResult = try {
            aiRepository.ask(
                question = userMsg.content,
                attachmentPath = userMsg.localAttachmentUri,
                conversationSummary = currentSummary,
                styleOverride = styleOverride,
                onDelta = { chunk -> streamBus.append(chunk) },
                onRestart = { streamBus.restart() }
            )
        } catch (e: Throwable) {
            streamBus.end()
            throw e
        }

        val outcome = when (aiResult) {
            is AppResult.Success -> {
                chatRepository.saveAiAnswerAndRewardXp(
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
        // Bản chính thức đã nằm trong Room (hoặc đã báo lỗi) ⇒ gỡ thẻ trả lời tạm.
        streamBus.end()
        return outcome
    }

    /** Tối đa [HISTORY_TURNS] tin gần nhất của hội thoại này (trừ câu đang hỏi), mỗi tin cắt ngắn để tiết kiệm token. */
    private suspend fun buildConversationHistory(userMsg: MessageEntity): String? {
        val previous = chatRepository.observeMessages(userMsg.conversationLocalId).first()
            .filter { it.localId != userMsg.localId && it.createdAt < userMsg.createdAt }
            .filterNot { ChatRepositoryImpl.isGuardMessage(it.content) }
            .takeLast(HISTORY_TURNS)
        if (previous.isEmpty()) return null
        return buildString {
            appendLine("[Các lượt gần nhất của CHÍNH hội thoại này]")
            for (m in previous) {
                if (m.sender == ChatRepositoryImpl.SENDER_USER) {
                    if (m.content != ChatRepositoryImpl.ATTACHMENT_ONLY_QUESTION) appendLine("Học sinh: ${m.content.trim().take(240)}")
                    else appendLine("Học sinh: (gửi kèm ảnh / tệp)")
                } else {
                    val parsed = ChatRepositoryImpl.parseStructuredAiMessage(m.content)
                    appendLine("Trợ lý: ${parsed.stepsMarkdown.trim().replace(Regex("\\s+"), " ").take(320)}")
                }
            }
        }.trim()
    }

    /** Đoán phong cách của một câu trả lời đã lưu: có "Bước N:" ⇒ từng bước; ngắn ⇒ ngắn gọn; còn lại ⇒ chi tiết. */
    private fun inferStyle(answer: String): String = when {
        Regex("(?m)^\\s*Bước\\s*\\d").containsMatchIn(answer) -> AppConstants.ExplanationStyle.STEP_BY_STEP
        answer.length < 520 -> AppConstants.ExplanationStyle.CONCISE
        else -> AppConstants.ExplanationStyle.EXAMPLE
    }

    private fun normalizeStyle(style: String?): String = when (style) {
        AppConstants.ExplanationStyle.CONCISE -> AppConstants.ExplanationStyle.CONCISE
        AppConstants.ExplanationStyle.EXAMPLE -> AppConstants.ExplanationStyle.EXAMPLE
        else -> AppConstants.ExplanationStyle.STEP_BY_STEP
    }

    private companion object {
        const val HISTORY_TURNS = 6
        const val JUDGE_MIN_SIMILARITY = 0.75f
        const val JUDGE_TIMEOUT_MS = 2_500L
        const val REPEAT_NOTE = "Bạn đã hỏi ý này ở trên, mình nhắc lại nhanh nhé:"
    }
}
