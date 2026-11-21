package com.aistudymentor.usecase.history

import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/**
 * Bật / tắt "lưu cả hội thoại" (conversations.is_favorite) từ trang Lịch sử. Dùng chung đường ghi với nút Lưu
 * ở màn Chat ([IChatRepository.toggleConversationFavorite]: ghi Room + Outbox) ⇒ 2 nơi luôn đồng bộ.
 * Trả về trạng thái mới (`true` = đã lưu).
 */
class ToggleConversationFavoriteUseCase @Inject constructor(private val chatRepository: IChatRepository) {
    suspend operator fun invoke(conversationLocalId: Long): AppResult<Boolean> {
        if (conversationLocalId <= 0L) return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Thiếu hội thoại cần lưu.")
        return chatRepository.toggleConversationFavorite(conversationLocalId)
    }
}
