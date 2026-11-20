package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.repository.IRewardAvatarRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

class EquipAvatarUseCase @Inject constructor(private val repository: IRewardAvatarRepository) {
    suspend operator fun invoke(rewardId: Long?): AppResult<Unit> {
        if (rewardId != null && rewardId <= 0) {
            return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Phần thưởng không hợp lệ.")
        }
        return repository.equipAvatar(rewardId)
    }
}
