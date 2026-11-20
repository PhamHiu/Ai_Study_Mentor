package com.aistudymentor.data.local.dao

/** Projection thống kê theo quiz, không phải bảng mới. */
data class AchievementQuizRow(
    val quizLocalId: Long,
    val subject: String?,
    val perfect: Boolean,
    val qualified: Boolean
)
