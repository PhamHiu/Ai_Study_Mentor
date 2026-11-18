package com.aistudymentor.data.local.dao

import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.utils.DateUtils

/** Projection truy vấn, không phải bảng Room mới. Giữ epoch millis ở DAO, đổi ISO ở Repository. */
data class HistoryRow(
    val localId: Long,
    val uid: String,
    val title: String?,
    val subject: String?,
    val summary: String?,
    val questionCount: Long,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDto() = HistoryItemDto(localId, uid, title, subject, summary, questionCount,
        DateUtils.toIso(createdAt), DateUtils.toIso(updatedAt))
}
