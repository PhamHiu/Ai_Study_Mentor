package com.aistudymentor.data.remote.dto.sync

import kotlinx.serialization.Serializable

/** `data` của response `POST /api/v1/sync/push` — 1 kết quả / mục, cùng thứ tự gửi. */
@Serializable
data class SyncPushResultDto(
    val results: List<SyncChangeResultDto>
)
