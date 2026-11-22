package com.aistudymentor.data.remote.dto.config

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * `data` của `GET /api/v1/config?version=` (05, Mục 5.7). `changed = false` ⇒ `settings`, `rewards` = null.
 * `settings`: khóa `app_settings` giữ nguyên (vd `ai.primary_model`), giá trị giữ nguyên kiểu JSON.
 * `latestSeq`: `sync_seq` lớn nhất của user theo từng loại `entity` (D9 — bỏ qua pull khi con trỏ đã bằng).
 */
@Serializable
data class ConfigResponseDto(
    val changed: Boolean,
    val version: Long,
    val latestSeq: Map<String, Long>,
    val settings: Map<String, JsonElement>? = null,
    val rewards: List<LevelRewardDto>? = null
)
