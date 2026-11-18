package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.remote.dto.record.UserRewardDto
import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/** Nhận vào bộ sưu tập; chưa áp dụng avatar/theme. Repository giữ transaction và idempotency. */
class ClaimRewardUseCase @Inject constructor(private val repository: IGamificationRepository) {
    suspend operator fun invoke(rewardId: Long): AppResult<UserRewardDto> {
        if (rewardId <= 0) return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Phần thưởng không hợp lệ.")
        return repository.claimReward(rewardId)
    }
}
