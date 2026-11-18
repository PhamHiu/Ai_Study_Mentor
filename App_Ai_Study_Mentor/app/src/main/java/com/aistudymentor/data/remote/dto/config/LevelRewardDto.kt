package com.aistudymentor.data.remote.dto.config

import kotlinx.serialization.Serializable

/**
 * Danh mục level_rewards trong GET /config (06, Mục 3/6.1; 05, Mục 5.1).
 * Server sở hữu danh mục; demo nạp sẵn vào Room. Không chứa trạng thái nhận thưởng của user.
 */
@Serializable
data class LevelRewardDto(
    val rewardId: Long,
    val levelRequired: Int,
    val rewardName: String,
    val description: String? = null,
    /** avatar | theme | badge */
    val rewardType: String,
    val rewardValue: String? = null
)
