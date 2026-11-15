package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Bảng `ai_usage_logs` — nhật ký mỗi lần gọi AI (quota, F45, ADM03; 06, Mục 4.1, 6.1). Người dùng chính: B.
 *
 * Dùng để: đếm quota trong ngày (theo `feature`, `created_at`) và backup cho Admin theo dõi.
 * Bảng chỉ thêm ⇒ không có `row_version`, gửi với version 1. Không lưu `cost_usd` (server tự tính).
 */
@Entity(
    tableName = "ai_usage_logs",
    indices = [
        Index(value = ["uid"], unique = true),
        Index(value = ["feature", "created_at"])   // đếm quota hôm nay theo chức năng
    ]
)
data class AiUsageLogEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,

    val uid: String = UUID.randomUUID().toString(),

    /** `AppConstants.AiFeature`: chat | image_extract | enhance | game | practice | insight */
    val feature: String,

    /** gemini | openai */
    val provider: String,

    val model: String,

    @ColumnInfo(name = "input_tokens") val inputTokens: Int = 0,

    @ColumnInfo(name = "output_tokens") val outputTokens: Int = 0,

    /** success | error */
    val status: String,

    @ColumnInfo(name = "error_message") val errorMessage: String? = null,

    @ColumnInfo(name = "created_at") val createdAt: Long
)
