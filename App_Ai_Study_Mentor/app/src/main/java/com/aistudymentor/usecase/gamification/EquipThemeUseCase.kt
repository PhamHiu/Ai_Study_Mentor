package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.repository.IRewardThemeRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

class EquipThemeUseCase @Inject constructor(private val repository: IRewardThemeRepository) {
    suspend operator fun invoke(rewardId: Long?): AppResult<Unit> {
        if (rewardId != null && rewardId <= 0) {
            return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Phần thưởng không hợp lệ.")
        }
        return repository.equipTheme(rewardId)
    }
}
