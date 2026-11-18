package com.aistudymentor.data.remote.dto.record

import kotlinx.serialization.Serializable

/**
 * Phần data của loại đồng bộ user_reward (06, Mục 6.1; 05, Mục 5.3).
 * uid / rowVersion thuộc khung đồng bộ. Chưa có bản ghi cho rewardId nghĩa là còn khóa.
 */
@Serializable
data class UserRewardDto(
    val rewardId: Long,
    /** unclaimed | claimed */
    val status: String,
    /** ISO 8601 UTC. */
    val unlockedAt: String,
    /** ISO 8601 UTC; null khi chưa nhận. */
    val claimedAt: String? = null
)
