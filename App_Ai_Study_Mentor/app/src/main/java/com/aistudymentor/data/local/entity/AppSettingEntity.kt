package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Bảng `app_settings` — BẢN SAO cấu hình của server (quota, prompt, model AI, mốc level…).
 * App **chỉ đọc** (06, Mục 6.1). Chủ sở hữu: A.
 *
 * - Giai đoạn demo: bảng trống ⇒ `IConfigRepository` trả giá trị mặc định trong `AppConstants.Defaults`.
 * - Giai đoạn đồng bộ: `ISyncRepository` ghi đè toàn bộ khi `GET /config` trả `changed: true`.
 *
 * Tên khóa: `AppConstants.ConfigKey.*`.
 */
@Entity(tableName = "app_settings")
data class AppSettingEntity(
    /** Tên khóa, vd `quota.chat_per_day`. */
    @PrimaryKey @ColumnInfo(name = "setting_key") val settingKey: String,

    /** Giá trị dạng JSON: số `30` · chuỗi `"gemini-2.5-flash"` · danh sách `[100,250,500]`. */
    @ColumnInfo(name = "setting_value") val settingValue: String,

    /** Thời điểm cập nhật (epoch millis UTC). */
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)
