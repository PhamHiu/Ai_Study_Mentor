package com.aistudymentor.data.remote.dto.sync

import kotlinx.serialization.Serializable

/** Body của `POST /api/v1/sync/push` — tối đa 100 mục, cha trước con (11, Mục 2.6). */
@Serializable
data class SyncPushRequestDto(
    val changes: List<SyncChangeDto>
)
