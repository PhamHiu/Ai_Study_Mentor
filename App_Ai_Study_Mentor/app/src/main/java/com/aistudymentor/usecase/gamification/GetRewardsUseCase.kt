package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.utils.AppConstants
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

/** 06, Mục 6.1: không có user_level_rewards = còn khóa; không suy ra quyền nhận chỉ từ level UI. */
class GetRewardsUseCase @Inject constructor(private val repository: IGamificationRepository) {
    operator fun invoke(): Flow<List<RewardItem>> = combine(
        repository.observeRewards(), repository.observeUserRewards()
    ) { catalog, userRewards ->
        val owned = userRewards.associateBy { it.rewardId }
        catalog.filterNot { com.aistudymentor.utils.Achievement.isAchievement(it.rewardType, it.rewardValue) }
            .sortedWith(compareBy({ it.levelRequired }, { it.rewardId })).map { reward ->
            val state = when (owned[reward.rewardId]?.status) {
                AppConstants.RewardStatus.UNCLAIMED -> RewardAvailability.AVAILABLE
                AppConstants.RewardStatus.CLAIMED -> RewardAvailability.CLAIMED
                else -> RewardAvailability.LOCKED
            }
            RewardItem(reward, state)
        }
    }.distinctUntilChanged()
}
