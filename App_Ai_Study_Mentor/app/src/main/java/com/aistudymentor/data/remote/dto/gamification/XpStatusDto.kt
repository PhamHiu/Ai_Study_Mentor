package com.aistudymentor.data.remote.dto.gamification

import kotlinx.serialization.Serializable

/** XP / level / streak cho Home và Reward, tính từ Room (06, Mục 5.1; F33/F34). */
@Serializable
data class XpStatusDto(
    val totalXp: Long,
    /** Level bắt đầu từ 1. */
    val level: Int,
    /** Mốc XP tích lũy bắt đầu level hiện tại; level 1 có mốc 0. */
    val currentLevelMinXp: Long,
    /** Mốc XP tích lũy lên level kế; null khi không còn mốc biểu diễn được bằng Long. */
    val nextLevelMinXp: Long?,
    /** Số ngày liên tiếp có XP, theo Asia/Ho_Chi_Minh; hết chuỗi thì bằng 0. */
    val currentStreak: Int,
    val longestStreak: Int,
    /** XP thực từ thứ Hai 00:00 đến thứ Hai kế, giờ Việt Nam; không phải tổng XP cả đời. */
    val weeklyXp: Long = 0
)
