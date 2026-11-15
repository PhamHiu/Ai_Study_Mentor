package com.aistudymentor.usecase.feedback

import com.aistudymentor.data.repository.IFeedbackRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/**
 * [Bước 7 — UseCase] Gửi phản hồi (F59; 06, Mục 5.2 và 10).
 *
 * Luật nghiệp vụ nằm Ở ĐÂY (không ở ViewModel, không ở Repository):
 * - Cắt khoảng trắng 2 đầu nội dung.
 * - Nội dung không rỗng, không quá `AppConstants.Feedback.MAX_LENGTH` ký tự.
 * - Loại phản hồi phải hợp lệ (`AppConstants.FeedbackCategory.ALL`).
 */
class SendFeedbackUseCase @Inject constructor(
    private val feedbackRepository: IFeedbackRepository
) {
    suspend operator fun invoke(category: String, content: String): AppResult<Long> {
        val text = content.trim()
        return when {
            category !in AppConstants.FeedbackCategory.ALL ->
                AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Loại phản hồi không hợp lệ")
            text.isEmpty() ->
                AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Nội dung không được để trống")
            text.length > AppConstants.Feedback.MAX_LENGTH ->
                AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Nội dung tối đa ${AppConstants.Feedback.MAX_LENGTH} ký tự")
            else -> feedbackRepository.send(category, text)
        }
    }
}
