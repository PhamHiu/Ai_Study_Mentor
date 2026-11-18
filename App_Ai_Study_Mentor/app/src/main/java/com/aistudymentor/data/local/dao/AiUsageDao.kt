package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.aistudymentor.data.local.entity.AiUsageLogEntity

/** Dao KHUNG của `ai_usage_logs` (06, Mục 4.1). Chủ: B — thêm truy vấn ở cuối. */
@Dao
interface AiUsageDao {

    /** Ghi 1 lần gọi AI; trả `local_id`. */
    @Insert
    suspend fun insert(log: AiUsageLogEntity): Long

    @Query("SELECT * FROM ai_usage_logs WHERE uid = :uid")
    suspend fun findByUid(uid: String): AiUsageLogEntity?

    /**
     * Đếm số lần gọi AI thành công của [features] từ thời điểm [sinceMillis] — dùng kiểm tra quota.
     * `sinceMillis` thường là `DateUtils.startOfTodayMillis()`.
     */
    @Query("SELECT COUNT(*) FROM ai_usage_logs WHERE feature IN (:features) AND status = 'success' AND created_at >= :sinceMillis")
    suspend fun countSince(features: List<String>, sinceMillis: Long): Int

    // ── D: Home chỉ đọc hạn mức ──
    @Query("SELECT COUNT(*) FROM ai_usage_logs WHERE feature IN (:features) AND status = 'success' AND created_at >= :fromMillis AND created_at < :untilMillis")
    suspend fun countInWindow(features: List<String>, fromMillis: Long, untilMillis: Long): Int

    // ── B: thêm truy vấn ở đây ──
}
