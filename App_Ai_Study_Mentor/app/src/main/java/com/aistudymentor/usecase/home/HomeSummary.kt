package com.aistudymentor.usecase.home

import com.aistudymentor.data.remote.dto.gamification.XpStatusDto
import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.utils.LevelCalculator

/** Snapshot đọc cho Home; không lưu thêm bảng hay gọi AI. */
data class HomeSummary(
    val xp: XpStatusDto,
    val topics: List<HistoryItemDto>
) {
    val earnedInLevel: Long get() = (xp.totalXp - xp.currentLevelMinXp).coerceAtLeast(0)
    val levelSpan: Long? get() = xp.nextLevelMinXp?.let { (it - xp.currentLevelMinXp).coerceAtLeast(0) }
    val remainingToNext: Long? get() = xp.nextLevelMinXp?.let { (it - xp.totalXp).coerceAtLeast(0) }

    /** Tính trên khoảng XP của cấp hiện tại, không lấy totalXp / mốc cấp kế; tránh nhân tràn Long. */
    val progressPercent: Int get() = LevelCalculator.Progress(
        xp.level, xp.currentLevelMinXp, xp.nextLevelMinXp
    ).progressPercent(xp.totalXp)
}
