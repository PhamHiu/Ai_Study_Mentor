package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Bảng `user_level_rewards` — phần thưởng user ĐÃ MỞ / ĐÃ NHẬN (F35, F36; 06, Mục 6.1). Người dùng chính: D.
 *
 * App tạo dòng khi user lên đủ cấp (`unclaimed`), đổi `claimed` khi nhận. Chưa có dòng ⇒ phần thưởng còn khóa.
 * Sửa được ⇒ có `row_version`. Đồng bộ loại `user_reward`.
 *
 * `reward_id` trỏ tới `level_rewards` nhưng KHÔNG đặt khóa ngoại cứng: danh mục `level_rewards` bị thay toàn bộ
 * khi tải cấu hình — khóa ngoại sẽ chặn / xóa dây chuyền dữ liệu của user.
 */
@Entity(
    tableName = "user_level_rewards",
    indices = [
        Index(value = ["uid"], unique = true),
        Index(value = ["reward_id"], unique = true)   // mỗi phần thưởng chỉ mở 1 lần
    ]
)
data class UserLevelRewardEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,

    val uid: String = UUID.randomUUID().toString(),

    @ColumnInfo(name = "reward_id") val rewardId: Long,

    /** unclaimed | claimed */
    val status: String,

    @ColumnInfo(name = "unlocked_at") val unlockedAt: Long,

    @ColumnInfo(name = "claimed_at") val claimedAt: Long? = null,

    /** +1 khi đổi trạng thái (R11). */
    @ColumnInfo(name = "row_version") val rowVersion: Int = 1
)
