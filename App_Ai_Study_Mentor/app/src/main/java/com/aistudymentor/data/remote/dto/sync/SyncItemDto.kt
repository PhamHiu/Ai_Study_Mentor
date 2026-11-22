package com.aistudymentor.data.remote.dto.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * 1 mục của `GET /api/v1/sync/pull` (11, Mục 2.6). `seq` = `sync_seq` của dòng trên server.
 * Dòng đã xóa ⇒ `deleted = true`, `data = {}`. `rowVersion`: app `Int`, server `long`.
 */
@Serializable
data class SyncItemDto(
    val uid: String,
    val rowVersion: Int,
    val deleted: Boolean = false,
    val seq: Long,
    val data: JsonElement
)
