package com.aistudymentor.usecase.history

import com.aistudymentor.data.repository.IHistoryRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

class ToggleBookmarkUseCase @Inject constructor(private val repository: IHistoryRepository) {
    suspend operator fun invoke(messageUid: String): AppResult<Boolean> {
        if (messageUid.isBlank()) return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Thiếu câu trả lời cần đánh dấu.")
        return repository.toggleBookmark(messageUid)
    }
}
