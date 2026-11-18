package com.aistudymentor.data.local.dao

/** Projection đọc thống kê; không phải entity, không thay schema Room. */
data class ProgressQuestionRow(val date: String, val subject: String?, val questionCount: Long)

data class ProgressAttemptRow(
    val date: String,
    val completedAttempts: Long,
    val totalAnswers: Long,
    val correctAnswers: Long,
    val reviewTimeMillis: Long
)
