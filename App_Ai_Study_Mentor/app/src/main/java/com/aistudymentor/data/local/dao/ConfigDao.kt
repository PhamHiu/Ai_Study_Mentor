package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.aistudymentor.data.local.entity.AppSettingEntity
import kotlinx.coroutines.flow.Flow

/**
 * Truy vấn bảng `app_settings`. Ai được dùng (luật A3): chỉ Repository
 * (`ConfigRepositoryImpl` đọc · `SyncRepositoryImpl` ghi ở giai đoạn Đồng bộ).
 */
@Dao
interface ConfigDao {

    /** Đọc 1 setting; `null` nếu chưa có. */
    @Query("SELECT * FROM app_settings WHERE setting_key = :key")
    suspend fun get(key: String): AppSettingEntity?

    /** Theo dõi 1 setting (màn hình tự cập nhật khi cấu hình mới về). */
    @Query("SELECT * FROM app_settings WHERE setting_key = :key")
    fun observe(key: String): Flow<AppSettingEntity?>

    /** Thêm hoặc cập nhật nhiều setting (giai đoạn Đồng bộ: lưu kết quả `GET /config`). */
    @Upsert
    suspend fun upsertAll(settings: List<AppSettingEntity>)

    /** `GET /config` trả `changed = true` ⇒ thay TOÀN BỘ `app_settings` (11 Mục 3.1) — gọi cùng transaction với [upsertAll]. */
    @Query("DELETE FROM app_settings")
    suspend fun deleteAll()
}
