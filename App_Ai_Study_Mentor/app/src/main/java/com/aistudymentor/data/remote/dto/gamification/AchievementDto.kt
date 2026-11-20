package com.aistudymentor.data.remote.dto.gamification

/** Snapshot F36 từ Room. earnedAt là lúc ghi nhận đầu tiên (ISO UTC), không phải lúc sự kiện lịch sử diễn ra. */
data class AchievementDto(
    val rewardId: Long,
    val code: String,
    val name: String,
    val condition: String,
    val progress: Long,
    val target: Long,
    val earnedAt: String?
) {
    val earned: Boolean get() = earnedAt != null
}
