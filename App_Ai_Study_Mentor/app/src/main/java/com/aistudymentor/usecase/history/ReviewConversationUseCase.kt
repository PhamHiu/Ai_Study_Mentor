package com.aistudymentor.usecase.history

import com.aistudymentor.data.repository.IHistoryRepository
import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Chỉ xác nhận ôn khi còn hội thoại và có câu trả lời AI; không thưởng khi chỉ xem danh sách. */
class ReviewConversationUseCase @Inject constructor(
    private val history: IHistoryRepository,
    private val gamification: IGamificationRepository
) {
    suspend operator fun invoke(conversationLocalId: Long): AppResult<Int> {
        if (conversationLocalId <= 0) {
            return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Hội thoại không hợp lệ.")
        }
        return try {
            val conversation = history.observeConversation(conversationLocalId).first()
                ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Hội thoại không còn tồn tại.")
            if (history.observeMessages(conversationLocalId).first().none { it.sender == "ai" && it.content.isNotBlank() }) {
                return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Chưa có câu trả lời để ôn tập.")
            }
            // addXp tự kiểm tra ngày và chống race trong transaction, không dùng check-then-write tách rời.
            gamification.addXp(AppConstants.XpSourceType.REVIEW, conversation.uid, AppConstants.Xp.REVIEW)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Không thể xác nhận ôn tập. Vui lòng thử lại.")
        }
    }
}
