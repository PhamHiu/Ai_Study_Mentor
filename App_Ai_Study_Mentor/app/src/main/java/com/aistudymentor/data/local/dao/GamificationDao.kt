package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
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

    // ── D: XP · streak · phần thưởng ──
    @Query("SELECT COUNT(*) FROM level_rewards")
    suspend fun countLevelRewards(): Int

    /** Bootstrap chỉ thêm khi danh mục trống; không ghi đè cấu hình hiện có. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDefaultLevelRewards(rewards: List<LevelRewardEntity>)

    @Query("SELECT * FROM user_level_rewards ORDER BY reward_id")
    suspend fun getUserRewards(): List<UserLevelRewardEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM xp_ledger WHERE source_type = :type AND source_ref_uid = :ref)")
    suspend fun hasXp(type: String, ref: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM xp_ledger WHERE source_type = :type AND source_ref_uid = :ref AND created_at >= :start AND created_at < :end)")
    suspend fun hasXpBetween(type: String, ref: String, start: Long, end: Long): Boolean

    @Query("SELECT DISTINCT date(created_at / 1000, 'unixepoch', '+7 hours') FROM xp_ledger WHERE xp_amount > 0 ORDER BY 1")
    suspend fun getActiveDates(): List<String>

    @Query("SELECT * FROM level_rewards WHERE level_required <= :level ORDER BY level_required, reward_id")
    suspend fun getRewardsThroughLevel(level: Int): List<LevelRewardEntity>

    @Query("SELECT * FROM level_rewards WHERE reward_id = :rewardId")
    suspend fun findReward(rewardId: Long): LevelRewardEntity?

    @Query("SELECT * FROM user_level_rewards WHERE reward_id = :rewardId")
    suspend fun findUserReward(rewardId: Long): UserLevelRewardEntity?

    // ── D: XP theo kỳ, cùng ledger làm nguồn tổng XP. Chỉ đọc. ──
    @Query("SELECT COALESCE(SUM(xp_amount), 0) FROM xp_ledger WHERE (:fromMillis IS NULL OR created_at >= :fromMillis) AND (:untilMillis IS NULL OR created_at < :untilMillis)")
    suspend fun sumXpBetween(fromMillis: Long?, untilMillis: Long?): Long

    // ── D/F33: nhãn XP thực ở Chat; projection đọc, không thêm bảng/cột. ──
    @Query("""
        SELECT lower(m.uid) AS messageUid, SUM(x.xp_amount) AS xpAmount
        FROM messages m JOIN xp_ledger x ON lower(x.source_ref_uid) = lower(m.uid)
        WHERE m.conversation_local_id = :conversationLocalId AND m.sender = 'ai'
          AND x.source_type = 'chat' AND x.xp_amount > 0
          AND EXISTS(SELECT 1 FROM users)
        GROUP BY lower(m.uid)
    """)
    fun observeChatMessageXp(conversationLocalId: Long): Flow<List<ChatMessageXpRow>>

    // ── D/F36: sự kiện XP đã lưu, không tính nguồn lạ/XP 0/tương lai ──
    @Query("""
        SELECT COUNT(DISTINCT lower(source_ref_uid)) FROM xp_ledger
        WHERE source_type = 'chat' AND xp_amount > 0 AND created_at >= 0 AND created_at <= :now
    """)
    suspend fun countAchievementQuestions(now: Long): Long

    @Query("""
        SELECT DISTINCT date(created_at / 1000, 'unixepoch', '+7 hours') FROM xp_ledger
        WHERE xp_amount > 0 AND created_at >= 0 AND created_at <= :now
          AND source_type IN ('chat','practice','quiz','review','retake')
        ORDER BY 1
    """)
    suspend fun getAchievementXpDates(now: Long): List<String>

    @Query("""
        SELECT COUNT(*) FROM xp_ledger
        WHERE xp_amount > 0 AND created_at >= 0 AND created_at <= :now
          AND source_type IN ('chat','practice','quiz','review','retake')
          AND (CAST(strftime('%H', created_at / 1000, 'unixepoch', '+7 hours') AS INTEGER) >= 22
            OR CAST(strftime('%H', created_at / 1000, 'unixepoch', '+7 hours') AS INTEGER) < 5)
    """)
    suspend fun countAchievementNightXp(now: Long): Long

}

/** Projection D/F33, không phải entity/bảng Room. */
data class ChatMessageXpRow(val messageUid: String, val xpAmount: Long)
