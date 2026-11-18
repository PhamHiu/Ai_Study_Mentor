package com.aistudymentor.data.remote.dto.record

import kotlinx.serialization.Serializable

/**
 * Phần data của loại đồng bộ xp (06, Mục 6.1; 05, Mục 5.3).
 * uid / rowVersion thuộc khung SyncChangeDto / SyncItemDto, không lặp trong data.
 * Giai đoạn 1 chỉ chuẩn bị hợp đồng, chưa gửi server.
 */
@Serializable
data class XpEntryDto(
    /** AppConstants.XpSourceType: chat | practice | quiz | review | retake. */
    val sourceType: String,
    /** UUID của bản ghi nguồn, không phải local_id và không phải uid của dòng xp_ledger. */
    val sourceRefUid: String,
    val xpAmount: Int,
    /** ISO 8601 UTC. */
    val createdAt: String
)
