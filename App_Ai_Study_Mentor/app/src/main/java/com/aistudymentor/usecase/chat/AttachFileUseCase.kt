package com.aistudymentor.usecase.chat

import com.aistudymentor.data.repository.AttachedFileInfo
import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/**
 * [Bước 7 — UseCase] Kiểm tra tệp đính kèm (JPG, PNG, PDF, < 5 MiB) và chép vào bộ nhớ riêng của app
 * (F07; 06, Mục 5.2; Chủ: B).
 *
 * Tuân thủ luật A7: chỉ gọi [IChatRepository], không giữ `Context`.
 */
class AttachFileUseCase @Inject constructor(
    private val chatRepository: IChatRepository
) {
    suspend operator fun invoke(sourceUriString: String): AppResult<AttachedFileInfo> {
        val trimmed = sourceUriString.trim()
        if (trimmed.isEmpty()) {
            return AppResult.Error(
                AppConstants.ErrorCode.VALIDATION,
                "Chưa chọn tệp đính kèm."
            )
        }
        return chatRepository.saveAttachment(trimmed)
    }
}
