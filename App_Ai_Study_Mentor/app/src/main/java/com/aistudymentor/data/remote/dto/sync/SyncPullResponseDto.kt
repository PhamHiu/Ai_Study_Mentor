package com.aistudymentor.data.remote.dto.sync

import kotlinx.serialization.Serializable

/** `data` của response `GET /api/v1/sync/pull`. `hasMore` ⇒ gọi tiếp với `after = nextAfter`. */
@Serializable
data class SyncPullResponseDto(
    val items: List<SyncItemDto>,
    val nextAfter: Long,
    val hasMore: Boolean
)
