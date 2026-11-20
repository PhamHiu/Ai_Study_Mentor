package com.aistudymentor.data.repository

import com.aistudymentor.data.remote.dto.gamification.AchievementDto
import kotlinx.coroutines.flow.Flow

interface IAchievementRepository {
    /**
     * Đọc thành tích thật và tự trao huy hiệu đủ điều kiện trong transaction:
     * user_level_rewards CLAIMED + Outbox user_reward. Ghi một lần; không thêm XP/sửa profile.
     * Đã đạt được giữ nguyên dù nguồn bị xóa/streak đứt. Chưa có profile trả rỗng, lỗi truyền để retry.
     */
    fun observeAchievements(): Flow<List<AchievementDto>>
}
