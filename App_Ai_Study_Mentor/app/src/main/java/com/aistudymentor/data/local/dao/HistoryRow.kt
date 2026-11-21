package com.aistudymentor.data.local.dao

import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.utils.DateUtils
import com.aistudymentor.utils.ConversationSummaryText

/** Projection truy vấn, không phải bảng Room mới. Giữ epoch millis ở DAO, đổi ISO ở Repository. */
data class HistoryRow(
    val localId: Long,
    val uid: String,
    val title: String?,
    val subject: String?,
    val summary: String?,
    val questionCount: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val messageCount: Long,
    val hasBookmark: Boolean,
    val isFavorite: Boolean = false
) {
    fun toDto() = HistoryItemDto(localId, uid, title, subject,
        summary?.let(ConversationSummaryText::unpack), questionCount,
        DateUtils.toIso(createdAt), DateUtils.toIso(updatedAt), messageCount, hasBookmark, isFavorite)
}
