package com.aistudymentor.usecase.history

import com.aistudymentor.data.repository.IHistoryAttachmentRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

class ReadHistoryAttachmentUseCase @Inject constructor(private val repository: IHistoryAttachmentRepository) {
    suspend operator fun invoke(messageUid: String, page: Int = 0, thumbnail: Boolean = false) =
        if (messageUid.isBlank() || messageUid.length > 128 || page < 0)
            AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Tin nhắn hoặc trang không hợp lệ.")
        else repository.read(messageUid, page, if (thumbnail) 480 else 1600, thumbnail)
}
