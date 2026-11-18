package com.aistudymentor.data.remote.dto.history

import kotlinx.serialization.Serializable

/** Thống kê câu hỏi theo môn từ Room (06, Mục 3, F19/F29). Dùng chung History và Progress. */
@Serializable
data class SubjectCountDto(
    /** Mã môn trong AppConstants.Subject; null là nhóm chưa xác định môn, vẫn được tính. */
    val subject: String?,
    /** Đếm tin nhắn của user, không đếm câu trả lời AI. */
    val questionCount: Long
)
