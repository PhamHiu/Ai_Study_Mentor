package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.remote.dto.config.LevelRewardDto

/** Chỉ dùng trong UseCase/UI; trạng thái trong Room vẫn là String theo AppConstants. */
enum class RewardAvailability { LOCKED, AVAILABLE, CLAIMED }

data class RewardItem(val reward: LevelRewardDto, val availability: RewardAvailability)
