package com.aistudymentor.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.usecase.chat.CheckDuplicateQuestionUseCase
import com.aistudymentor.usecase.chat.GetAiAnswerUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Đồng bộ nền (06, Mục 8.2): dọn ⇒ cấu hình ⇒ FCM ⇒ hỏi AI ⇒ push ⇒ pull ⇒ kết thúc.
 *
 * Phần A (Thông báo) — Bước 2: `PUT /me/fcm-token` nếu có token chờ (11, Mục 2.5).
 *
 * Phần B phụ trách:
 * - Bước 0: Đưa các tin nhắn `PROCESSING` bị treo (do app tắt giữa chừng) về lại `RECEIVED`.
 * - Bước 3: Duyệt các tin nhắn `user` có `request_state = RECEIVED` theo thứ tự tạo:
 *   + Nếu là câu đầu kèm ảnh/PDF chưa kiểm tra trùng lúc offline ⇒ rút đề chữ kiểm tra trùng trước;
 *     nếu trùng thì gán `conversations.duplicate_of_local_id` và dừng để người dùng chọn khi mở hội thoại.
 *   + Gọi `GetAiAnswerUseCase` để lấy câu trả lời AI, lưu Room + cộng XP.
 */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val chatRepository: IChatRepository,
    private val syncRepository: ISyncRepository,
    private val checkDuplicateQuestionUseCase: CheckDuplicateQuestionUseCase,
    private val getAiAnswerUseCase: GetAiAnswerUseCase
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            // Bước 0 (B): Đưa các câu hỏi PROCESSING bị treo về lại RECEIVED
            chatRepository.resetStuckProcessingMessages()

            // Bước 2 (A): PUT /me/fcm-token nếu có token chờ. Lỗi ⇒ token giữ lại chờ lượt sau.
            syncRepository.sendPendingFcmToken()

            // Bước 3 (B): Xử lý các câu hỏi RECEIVED đang chờ AI trả lời
            val pendingMessages = chatRepository.getPendingUserMessages()
            for (msg in pendingMessages) {
                val conv = chatRepository.getConversation(msg.conversationLocalId) ?: continue
                if (conv.duplicateOfLocalId != null) {
                    // Đang chờ người dùng chọn ở popup phát hiện trùng
                    continue
                }

                // Kiểm tra trùng cho câu đầu tiên chỉ đính kèm ảnh/PDF được soạn lúc offline (06, Mục 9.2)
                val msgCount = chatRepository.countMessages(conv.localId)
                if (msgCount <= 1 && !msg.localAttachmentUri.isNullOrBlank()) {
                    val isDup = checkDuplicateQuestionUseCase.checkAndMarkOfflineAttachmentDuplicate(
                        conversationLocalId = conv.localId,
                        localAttachmentPath = msg.localAttachmentUri
                    )
                    if (isDup) continue
                }

                val answerResult = getAiAnswerUseCase(msg.localId)
                if (answerResult is AppResult.Error && answerResult.code == AppConstants.ErrorCode.NETWORK) {
                    return Result.retry()
                }
            }

            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
