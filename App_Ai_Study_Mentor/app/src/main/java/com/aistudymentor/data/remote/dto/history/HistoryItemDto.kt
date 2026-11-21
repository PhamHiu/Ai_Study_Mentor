package com.aistudymentor.data.remote.dto.history

import kotlinx.serialization.Serializable

/**
 * Một hội thoại trong lịch sử / gợi ý ôn tập (06, Mục 3 và 5.1; F16–F20).
 * Do Room tổng hợp, không gọi API lịch sử. localId chỉ dùng điều hướng trên máy.
 * Thời gian DTO là ISO 8601 UTC; uid dùng làm sourceRefUid khi cộng XP ôn tập.
 */
@Serializable
data class HistoryItemDto(
    val localId: Long,
    val uid: String,
    val title: String?,
    val subject: String?,
    val summary: String?,
    /** Số tin nhắn của user trong hội thoại, không đếm câu trả lời AI. */
    val questionCount: Long,
    val createdAt: String,
    val updatedAt: String,
    /** Tất cả tin nhắn user/AI; khác questionCount dùng cho thống kê câu hỏi. */
    val messageCount: Long = 0,
    /** Có ít nhất một câu trả lời AI được đánh dấu; không dùng conversations.is_favorite. */
    val hasBookmark: Boolean = false,
    /** Cả hội thoại được lưu (conversations.is_favorite — nút Lưu ở màn Chat / bookmark ở Lịch sử). */
    val isFavorite: Boolean = false
) {
    /** Trang Lịch sử coi hội thoại là "đã lưu" khi được lưu cả hội thoại HOẶC có câu trả lời đã lưu. */
    val isSaved: Boolean get() = isFavorite || hasBookmark
}
