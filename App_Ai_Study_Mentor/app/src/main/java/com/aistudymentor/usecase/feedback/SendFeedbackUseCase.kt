package com.aistudymentor.usecase.feedback

import com.aistudymentor.data.repository.IFeedbackRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/**
 * [Bước 7 — UseCase] Gửi phản hồi (F59; 06, Mục 5.2 và 10).
 *
 * Luật nghiệp vụ nằm Ở ĐÂY (không ở ViewModel, không ở Repository):
 * - Cắt khoảng trắng 2 đầu tiêu đề và nội dung.
 * - Tiêu đề bắt buộc, tối đa `TITLE_MAX_LENGTH`, KHÔNG chứa dấu ":" (dấu ":" đầu tiên là chỗ tách tiêu đề khi hiển thị).
 * - Gửi đi 1 chuỗi `"tiêu đề: nội dung"` vào cột `content` sẵn có — không đổi DB / DTO / server.
 * - Cả chuỗi không quá `AppConstants.Feedback.MAX_LENGTH` ký tự (giới hạn server).
 * - Loại phản hồi phải hợp lệ (`AppConstants.FeedbackCategory.ALL`).
 */
class SendFeedbackUseCase @Inject constructor(
    private val feedbackRepository: IFeedbackRepository
) {
    suspend operator fun invoke(category: String, title: String, content: String): AppResult<Long> {
        val head = title.trim()
        val text = content.trim()
        val combined = head + AppConstants.Feedback.TITLE_SEPARATOR + text
        return when {
            category !in AppConstants.FeedbackCategory.ALL -> invalid("Loại phản hồi không hợp lệ")
            head.isEmpty() -> invalid(TITLE_EMPTY)
            head.length > AppConstants.Feedback.TITLE_MAX_LENGTH ->
                invalid("Tiêu đề tối đa ${AppConstants.Feedback.TITLE_MAX_LENGTH} ký tự")
            ':' in head -> invalid(TITLE_COLON)
            text.isEmpty() -> invalid(CONTENT_EMPTY)
            combined.length > AppConstants.Feedback.MAX_LENGTH ->
                invalid("Nội dung tối đa ${AppConstants.Feedback.MAX_LENGTH - head.length - AppConstants.Feedback.TITLE_SEPARATOR.length} ký tự")
            else -> feedbackRepository.send(category, combined)
        }
    }

    private fun invalid(message: String) = AppResult.Error(AppConstants.ErrorCode.VALIDATION, message)

    companion object {
        const val TITLE_EMPTY = "Tiêu đề không được để trống"
        const val TITLE_COLON = "Tiêu đề không được chứa dấu \":\""
        const val CONTENT_EMPTY = "Nội dung không được để trống"
    }
}
