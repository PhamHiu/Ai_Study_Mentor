package com.aistudymentor.data.remote.dto.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * 1 mục của `POST /api/v1/sync/push` (11, Mục 2.6). Tên + field GIỐNG HỆT `DTOs/Sync/SyncChangeDto` của server.
 * `data` = DTO bản ghi của loại [entity] (`dto/record/`); xóa (D5) ⇒ `deleted = true`, `data = {}`.
 * `rowVersion`: app `Int` (khớp Room), server `long`.
 */
@Serializable
data class SyncChangeDto(
    /** `AppConstants.SyncEntity` */
    val entity: String,
    val uid: String,
    val rowVersion: Int,
    val deleted: Boolean = false,
    val data: JsonElement
)
