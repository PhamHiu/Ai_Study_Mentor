package com.aistudymentor.sync

import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.data.repository.sync.SyncOutcome
import com.aistudymentor.usecase.auth.LogoutUseCase
import com.aistudymentor.usecase.chat.CheckDuplicateQuestionUseCase
import com.aistudymentor.usecase.chat.GetAiAnswerUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/** Kết quả 1 lượt cho WorkManager. */
enum class SyncRunResult { SUCCESS, RETRY }

/**
 * Thân của [SyncWorker.doWork] (11 Mục 2.5) — tách ra để test được không cần WorkManager.
 *
 * - Bước 0 + 3 (B): tin nhắn `PROCESSING` treo ⇒ `RECEIVED`; hỏi AI từng câu `RECEIVED` (TRƯỚC push để câu trả lời được backup
 *   ngay lượt này). Câu đầu kèm ảnh / PDF soạn lúc offline ⇒ kiểm tra trùng trước. Lỗi mạng ⇒ dừng hỏi AI nhưng vẫn đồng bộ.
 *   Lỗi khác (vd chưa có khóa AI) ⇒ câu đó giữ nguyên, đi tiếp.
 * - Bước 0–2, 4–6: [ISyncRepository.runSync]. Hết phiên / bị khóa ⇒ đăng xuất GIỮ Room + Outbox ([LogoutUseCase] `force = true`)
 *   ⇒ UI đang nghe phiên tự về màn đăng nhập; đăng nhập lại đúng user thì đồng bộ tiếp (11 Mục 3.3).
 * - [SyncMode.PUSH] / [SyncMode.RESTORE] (màn Đồng bộ): bỏ bước hỏi AI, chỉ tải lên / chỉ tải lại toàn bộ.
 */
class SyncRunner @Inject constructor(
    private val chatRepository: IChatRepository,
    private val checkDuplicateQuestionUseCase: CheckDuplicateQuestionUseCase,
    private val getAiAnswerUseCase: GetAiAnswerUseCase,
    private val syncRepository: ISyncRepository,
    private val logoutUseCase: LogoutUseCase
) {
    suspend fun run(mode: SyncMode = SyncMode.FULL): SyncRunResult {
        val outcome = when (mode) {
            SyncMode.FULL -> { answerPendingQuestions(); syncRepository.runSync() }
            SyncMode.PUSH -> syncRepository.runPush()
            SyncMode.RESTORE -> syncRepository.runRestore()
        }
        return when (outcome) {
            SyncOutcome.OK -> SyncRunResult.SUCCESS
            SyncOutcome.RETRY -> SyncRunResult.RETRY
            SyncOutcome.UNAUTHORIZED, SyncOutcome.LOCKED -> { logoutUseCase(force = true); SyncRunResult.SUCCESS }
        }
    }

    private suspend fun answerPendingQuestions() {
        chatRepository.resetStuckProcessingMessages()
        for (msg in chatRepository.getPendingUserMessages()) {
            val conv = chatRepository.getConversation(msg.conversationLocalId) ?: continue
            if (conv.duplicateOfLocalId != null) continue                  // đang chờ người dùng chọn ở popup phát hiện trùng
            // Kiểm tra trùng cho câu đầu tiên chỉ đính kèm ảnh/PDF được soạn lúc offline (06, Mục 9.2)
            if (chatRepository.countMessages(conv.localId) <= 1 && !msg.localAttachmentUri.isNullOrBlank()) {
                val isDup = checkDuplicateQuestionUseCase.checkAndMarkOfflineAttachmentDuplicate(
                    conversationLocalId = conv.localId,
                    localAttachmentPath = msg.localAttachmentUri
                )
                if (isDup) continue
            }
            val answer = getAiAnswerUseCase(msg.localId)
            if (answer is AppResult.Error && answer.code == AppConstants.ErrorCode.NETWORK) return
        }
    }
}
