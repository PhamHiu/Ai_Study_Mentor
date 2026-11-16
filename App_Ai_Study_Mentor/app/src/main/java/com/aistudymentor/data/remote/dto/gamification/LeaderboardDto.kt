package com.aistudymentor.data.remote.dto.gamification

import kotlinx.serialization.Serializable

/**
 * Hợp đồng bảng xếp hạng tuần (06, Mục 5.1; 05, Mục 5.8; F37).
 * Chỉ chuẩn bị DTO ở giai đoạn 1; chưa gọi server, không lưu bảng xếp hạng vào Room.
 */
@Serializable
data class LeaderboardDto(
    /** Khoảng tuần [weekStart, weekEnd), ISO 8601 UTC. */
    val weekStart: String,
    val weekEnd: String,
    /** Tối đa 50 người, theo thứ hạng server trả về. */
    val entries: List<EntryDto>,
    /** Có thể nằm ngoài top 50; null nếu server chưa có thứ hạng của user hiện tại. */
    val myEntry: EntryDto?
) {
    @Serializable
    data class EntryDto(
        val userUid: String,
        val displayName: String?,
        val urlAvt: String?,
        /** Thứ hạng bắt đầu từ 1. */
        val rank: Int,
        val weeklyXp: Long,
        val level: Int
    )
}
