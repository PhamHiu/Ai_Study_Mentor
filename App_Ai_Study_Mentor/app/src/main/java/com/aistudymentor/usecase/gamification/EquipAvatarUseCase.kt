package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.data.repository.ICustomAvatarRepository
import com.aistudymentor.data.repository.IRewardAvatarRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Dùng avatar phần thưởng (hoặc `null` = bỏ). Chọn 1 avatar phần thưởng ⇒ bỏ luôn ảnh người dùng tự chọn từ máy
 * (ảnh tự chọn được ưu tiên hiển thị, nếu giữ lại thì avatar vừa chọn sẽ không hiện).
 */
class EquipAvatarUseCase @Inject constructor(
    private val repository: IRewardAvatarRepository,
    private val customAvatarRepository: ICustomAvatarRepository,
    private val accountRepository: IAccountRepository
) {
    suspend operator fun invoke(rewardId: Long?): AppResult<Unit> {
        if (rewardId != null && rewardId <= 0) {
            return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Phần thưởng không hợp lệ.")
        }
        val result = repository.equipAvatar(rewardId)
        if (result is AppResult.Success && rewardId != null) {
            accountRepository.observeProfile().first()?.userUid?.let { customAvatarRepository.clear(it) }
        }
        return result
    }
}
