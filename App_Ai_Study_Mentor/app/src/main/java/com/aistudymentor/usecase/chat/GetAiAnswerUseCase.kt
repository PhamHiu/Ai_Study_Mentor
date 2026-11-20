package com.aistudymentor.usecase.chat

import com.aistudymentor.data.local.entity.MessageEntity
import kotlinx.coroutines.CancellationException
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.ChitChatResponder
import com.aistudymentor.utils.ConversationTopic
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.NetworkMonitor
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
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
    private val accountRepository: com.aistudymentor.data.repository.IAccountRepository,
    private val streamBus: AiStreamBus,
    private val memoryManager: ConversationMemoryManager,
    private val questionTypeRouter: com.aistudymentor.usecase.chat.understanding.QuestionTypeRouter,
    private val answerStylePolicy: com.aistudymentor.usecase.chat.understanding.AnswerStylePolicy,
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
            val firstName = accountRepository.observeProfile().first()?.displayName?.trim()?.split(Regex("\\s+"))?.lastOrNull()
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
        if (!chatRepository.claimForProcessing(userMsg.localId)) {
            return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Câu hỏi này đang được xử lý.")
        }
        return try {
            answerClaimed(userMsg, styleOverride)
        } finally {
            // Thoát màn chat giữa chừng (hủy coroutine) hoặc gặp ngoại lệ ⇒ không để câu hỏi kẹt ở PROCESSING:
            // trả về FAILED để học sinh bấm "Thử lại" được ngay (các nhánh bình thường đã tự đặt COMPLETED / RECEIVED / FAILED).
            withContext(NonCancellable) {
                if (chatRepository.getMessage(userMsg.localId)?.requestState == AppConstants.RequestState.PROCESSING) {
                    chatRepository.updateRequestState(userMsg.localId, AppConstants.RequestState.FAILED, false)
                    streamBus.end(userMsg.localId)
                }
            }
        }
    }

    /** Phần trả lời sau khi đã giành quyền xử lý câu hỏi ([invoke] lo trả trạng thái nếu bị hủy giữa chừng). */
    private suspend fun answerClaimed(userMsg: MessageEntity, styleOverride: String?): AppResult<MessageEntity> {
        // Yêu cầu TẠO ẢNH rõ ràng ("vẽ cho em bức tranh…") ⇒ gọi model sinh ảnh thật, lưu tin kèm URL ảnh (không qua AI chữ).
        // Chưa có khóa tạo ảnh (bản release) ⇒ để AI chữ trả lời như câu hỏi thường.
        if (userMsg.localAttachmentUri.isNullOrBlank() && aiRepository.canGenerateImage()) {
            val imagePrompt = com.aistudymentor.utils.ImageRequestDetector.promptOf(userMsg.content)
            if (imagePrompt != null) {
                return when (val img = aiRepository.generateImage(imagePrompt)) {
                    is AppResult.Success -> saveAnswer(
                        userMessageLocalId = userMsg.localId,
                        aiAnswer = AiAnswerDto(
                            answer = "Ảnh minh họa cho: $imagePrompt\n<image>${img.data}</image>",
                            subject = "", // rỗng ⇒ giữ môn hiện tại của hội thoại (không đổi sang Khác)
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
        // Nhận diện loại câu hỏi (0 token) rồi chọn phong cách + ghi chú trình bày. styleOverride ở đây là style học sinh
        // CHỦ ĐỘNG chọn trên UI (null nếu chưa chọn) ⇒ Policy tự suy theo loại câu khi null.
        // Hội thoại đã có tóm tắt ⇔ đã có lượt hỏi đáp trước ⇒ câu này có thể là câu hỏi tiếp.
        val route = questionTypeRouter.classify(userMsg.content, hasPreviousContext = !baseSummary.isNullOrBlank())
        val policy = answerStylePolicy.choose(
            question = userMsg.content,
            route = route,
            explicitUiStyle = styleOverride,
            profileStyle = accountRepository.observeProfile().first()?.explanationStyle
        )
        // Nhận chữ theo luồng: hiện ngay trên màn hình, lưu Room 1 lần khi AI nói xong.
        // Mỗi câu hỏi một luồng chữ riêng (theo localId) ⇒ SyncWorker trả lời câu offline cùng lúc không trộn chữ.
        streamBus.begin(
            userMsg.conversationLocalId, userMsg.localId,
            stepMode = policy.explanationStyle == AppConstants.ExplanationStyle.STEP_BY_STEP
        )
        val aiResult = aiRepository.ask(
            question = userMsg.content,
            attachmentPath = userMsg.localAttachmentUri,
            conversationSummary = currentSummary,
            styleOverride = policy.explanationStyle,
            onDelta = { chunk -> streamBus.append(userMsg.localId, chunk) },
            onRestart = { streamBus.restart(userMsg.localId) },
            answerPolicyNote = policy.promptNote
        )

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
                    if (res is AppResult.Error) streamBus.end(userMsg.localId)
                }
            }
            is AppResult.Error -> {
                streamBus.end(userMsg.localId)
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
