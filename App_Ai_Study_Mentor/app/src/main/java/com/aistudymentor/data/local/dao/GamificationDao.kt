package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.aistudymentor.data.local.entity.LevelRewardEntity
import com.aistudymentor.data.local.entity.UserLevelRewardEntity
import com.aistudymentor.data.local.entity.XpLedgerEntity
import kotlinx.coroutines.flow.Flow

/**
 * Dao KHUNG của gamification: `xp_ledger` · `level_rewards` · `user_level_rewards` (06, Mục 3). Chủ: D.
 * D thêm truy vấn nghiệp vụ (streak, hasXpToday…) ở khối D.
 */
@Dao
interface GamificationDao {

    // ── Cơ bản (A tạo) ───────────────────────────────────────────────────

    /** Ghi 1 lần cộng XP; trả `local_id`. */
    @Insert
    suspend fun insertXp(entry: XpLedgerEntity): Long

    @Query("SELECT * FROM xp_ledger WHERE uid = :uid")
    suspend fun findXpByUid(uid: String): XpLedgerEntity?

    /** Tổng XP = nguồn để cập nhật `users.total_xp`. */
    @Query("SELECT COALESCE(SUM(xp_amount), 0) FROM xp_ledger")
    suspend fun sumXp(): Long

    /** Thêm / cập nhật danh mục phần thưởng (D nạp mẫu ở demo; đồng bộ cấu hình sau này). */
    @Upsert
    suspend fun upsertLevelRewards(rewards: List<LevelRewardEntity>)

    @Query("SELECT * FROM level_rewards ORDER BY level_required ASC")
    fun observeLevelRewards(): Flow<List<LevelRewardEntity>>

    @Insert
    suspend fun insertUserReward(reward: UserLevelRewardEntity): Long

    /** Đổi trạng thái phần thưởng (nhớ tăng `rowVersion`). */
    @Update
    suspend fun updateUserReward(reward: UserLevelRewardEntity)

    @Query("SELECT * FROM user_level_rewards WHERE uid = :uid")
    suspend fun findUserRewardByUid(uid: String): UserLevelRewardEntity?

    @Query("SELECT * FROM user_level_rewards")
    fun observeUserRewards(): Flow<List<UserLevelRewardEntity>>

    // ── D: thêm truy vấn ở đây ──
}
