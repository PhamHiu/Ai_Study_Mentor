package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Bảng `level_rewards` — DANH MỤC phần thưởng theo cấp (F35, F36; 06, Mục 6.1). Người dùng chính: D.
 *
 * Server tạo (R3) ⇒ khóa chính là `reward_id` của server. App CHỈ ĐỌC.
 * - Giai đoạn app độc lập: Repository nạp danh mục mặc định khi bảng trống cho mọi tài khoản
 *   (09, Mục 4.2); không tạo XP, hồ sơ hoặc trạng thái nhận giả.
 * - Giai đoạn đồng bộ: thay toàn bộ khi `GET /config` trả `changed: true` (server thắng).
 */
@Entity(tableName = "level_rewards")
data class LevelRewardEntity(
    @PrimaryKey @ColumnInfo(name = "reward_id") val rewardId: Long,

    /** Cấp tối thiểu để mở phần thưởng. */
    @ColumnInfo(name = "level_required") val levelRequired: Int,

    @ColumnInfo(name = "reward_name") val rewardName: String,

    val description: String? = null,

    /** avatar | theme | badge … */
    @ColumnInfo(name = "reward_type") val rewardType: String,

    /** Giá trị đi kèm (vd mã theme, URL avatar). */
    @ColumnInfo(name = "reward_value") val rewardValue: String? = null
)
