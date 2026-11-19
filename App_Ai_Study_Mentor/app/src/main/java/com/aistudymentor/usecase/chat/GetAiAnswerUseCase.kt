package com.aistudymentor.usecase.chat

import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.repository.ChatRepositoryImpl
import kotlinx.coroutines.CancellationException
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
    private val streamBus: AiStreamBus,
    private val memoryManager: ConversationMemoryManager,
    private val conversationDao: com.aistudymentor.data.local.dao.ConversationDao,
    private val questionTypeRouter: com.aistudymentor.usecase.chat.understanding.QuestionTypeRouter,
    private val answerStylePolicy: com.aistudymentor.usecase.chat.understanding.AnswerStylePolicy,
    private val imageGenClient: com.aistudymentor.data.remote.integration.ai.ImageGenClient,
    private val photoResolver: AnswerPhotoResolver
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

        // Giành quyền xử lý (CAS): nếu nơi khác (SyncWorker / bấm lặp) đã nhận câu này thì dừng, không gọi AI trùng / cộng XP đôi.
        if (conversationDao.claimForProcessing(userMsg.localId) != 1) {
            return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Câu hỏi này đang được xử lý.")
        }

        // Yêu cầu TẠO ẢNH ("tạo ảnh", "minh họa"…) ⇒ gọi model sinh ảnh thật, lưu tin kèm URL ảnh (không qua AI chữ).
        if (userMsg.localAttachmentUri.isNullOrBlank()) {
            val imagePrompt = imageRequestPrompt(userMsg.content)
            if (imagePrompt != null) {
                return when (val img = imageGenClient.generate(imagePrompt)) {
                    is AppResult.Success -> saveAnswer(
                        userMessageLocalId = userMsg.localId,
                        aiAnswer = AiAnswerDto(
                            answer = "Ảnh minh họa cho: $imagePrompt\n<image>${img.data}</image>",
                            subject = AppConstants.Subject.OTHER,
                            difficulty = AppConstants.Difficulty.EASY,
                            suggestedTitle = imagePrompt.take(40),
                            summary = "Ảnh minh họa"
                        )
                    )
                    is AppResult.Error -> {
                        chatRepository.updateRequestState(userMsg.localId, AppConstants.RequestState.FAILED, false)
                        img
                    }
                }
            }
        }

        // Chống trùng: chỉ GỢI Ý mở hội thoại cũ ở câu hỏi đầu (DuplicateDetector, 0 token). Không tự thay câu trả lời mới bằng đáp án cũ.

        // Ngữ cảnh = tóm tắt + vài lượt gần nhất của CHÍNH hội thoại này (không đọc các hội thoại khác).
        val baseSummary = chatRepository.getSummary(userMsg.conversationLocalId)
        val currentSummary = memoryManager.buildContext(userMsg, baseSummary)
        // Lịch sử thô CHÍNH hội thoại này để agent Koog nén khi đã dài (hội thoại ngắn: danh sách ngắn ⇒ không nén).
        val priorTurns = chatRepository.observeMessages(userMsg.conversationLocalId).first()
            .filter { it.localId != userMsg.localId && it.createdAt < userMsg.createdAt }
            .filterNot { ChatRepositoryImpl.isGuardMessage(it.content) }
            .takeLast(60)
            .mapNotNull { m ->
                if (m.sender == ChatRepositoryImpl.SENDER_USER) {
                    val t = if (m.content == ChatRepositoryImpl.ATTACHMENT_ONLY_QUESTION) "(gửi kèm ảnh/tệp)" else m.content.trim()
                    t.takeIf { it.isNotBlank() }?.let { com.aistudymentor.data.remote.integration.ai.KoogChatClient.ChatTurn(true, it) }
                } else {
                    val t = ChatRepositoryImpl.parseStructuredAiMessage(m.content).stepsMarkdown.trim()
                    t.takeIf { it.isNotBlank() }?.let { com.aistudymentor.data.remote.integration.ai.KoogChatClient.ChatTurn(false, it) }
                }
            }
        // Nhận diện loại câu hỏi (0 token) rồi chọn phong cách + ghi chú trình bày. styleOverride ở đây là style học sinh
        // CHỦ ĐỘNG chọn trên UI (null nếu chưa chọn) ⇒ Policy tự suy theo loại câu khi null.
        val route = questionTypeRouter.classify(userMsg.content, hasPreviousContext = priorTurns.isNotEmpty())
        val policy = answerStylePolicy.choose(
            question = userMsg.content,
            route = route,
            explicitUiStyle = styleOverride,
            profileStyle = profileDao.get()?.explanationStyle
        )
        // Nhận chữ theo luồng: hiện ngay trên màn hình, lưu Room 1 lần khi AI nói xong.
        streamBus.begin(userMsg.conversationLocalId, userMsg.localId)
        val aiResult = try {
            aiRepository.ask(
                question = userMsg.content,
                attachmentPath = userMsg.localAttachmentUri,
                conversationSummary = currentSummary,
                styleOverride = policy.explanationStyle,
                onDelta = { chunk -> streamBus.append(chunk) },
                onRestart = { streamBus.restart() },
                historyTurns = priorTurns,
                answerPolicyNote = policy.promptNote
            )
        } catch (e: Throwable) {
            streamBus.end()
            throw e
        }

        val outcome = when (aiResult) {
            is AppResult.Success -> {
                saveAnswer(
                    userMessageLocalId = userMsg.localId,
                    // Đánh dấu phong cách Từng bước ⇒ giao diện lộ dần từng bước (không phụ thuộc AI ghi nhớ).
                    aiAnswer = aiResult.data.copy(
                        // AI xin ảnh minh họa thật ⇒ tìm trên Wikimedia Commons rồi lưu kèm nguồn.
                        answer = photoResolver.resolve(aiResult.data.answer),
                        stepMode = policy.explanationStyle == AppConstants.ExplanationStyle.STEP_BY_STEP
                    )
                ).also { res ->
                    if (res is AppResult.Error) streamBus.end()
                }
            }
            is AppResult.Error -> {
                streamBus.end()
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
        return outcome
    }

    /** Nếu câu hỏi là yêu cầu TẠO ẢNH ⇒ trả về nội dung để sinh ảnh; ngược lại `null`. Nhận diện KHÔNG phụ thuộc dấu. */
    private fun imageRequestPrompt(content: String): String? {
        val text = content.trim()
        if (text.isBlank()) return null
        val norm = noDiacritics(text.lowercase())
        // "vẽ đồ thị" (norm "ve do thi") KHÔNG khớp các cụm này ⇒ không nhầm với tính năng đồ thị.
        val triggers = listOf(
            "tao anh", "tao hinh anh", "tao buc anh", "tao cho toi anh", "tao hinh",
            "ve anh", "ve hinh anh", "ve buc anh", "ve cho toi anh", "minh hoa"
        )
        return if (triggers.any { norm.contains(it) }) text else null
    }

    private fun noDiacritics(s: String): String =
        java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace('đ', 'd').replace('Đ', 'D')

    private companion object {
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
