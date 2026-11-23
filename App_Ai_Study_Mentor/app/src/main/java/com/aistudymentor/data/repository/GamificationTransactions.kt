package com.aistudymentor.data.repository

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.ConfigDao
import com.aistudymentor.data.local.dao.GamificationDao
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.dao.ProfileDao
import com.aistudymentor.data.local.entity.XpLedgerEntity
import com.aistudymentor.utils.*
import java.time.LocalDate

/**
 * Thành phần ghi dùng nội bộ các Repository: cùng một thuật toán XP, level, streak và mở thưởng.
 * Không tự mở transaction/hẹn sync. Caller bao grant() trong transaction của nghiệp vụ.
 * Chat lưu câu trả lời + XP nguyên tử; Repository không gọi Repository khác (06, A3/A4).
 */
internal class GamificationTransactions(
    private val db: AppDatabase,
    private val gamificationDao: GamificationDao,
    private val profileDao: ProfileDao,
    private val configDao: ConfigDao,
    private val outboxDao: OutboxDao
) {
    private val rewards = RewardCatalogTransactions(db, gamificationDao, outboxDao)

    /** Chỉ gọi bên trong transaction; thời điểm được lấy sau khi đã chiếm transaction Room. */
    suspend fun grant(sourceType: String, ref: String, xpAmount: Int, now: Long): AppResult<Int> {
        check(db.inTransaction()) { "XP phải được ghi trong transaction Room." }
        val profile = profileDao.get()
            ?: return error(AppConstants.ErrorCode.NO_DATA, "Chưa có hồ sơ học tập.")
        if (xpAmount == 0) return AppResult.Success(0)
        val daily = sourceType == AppConstants.XpSourceType.REVIEW || sourceType == AppConstants.XpSourceType.RETAKE
        val duplicate = if (daily) hasXpOnDay(sourceType, ref, now) else gamificationDao.hasXp(sourceType, ref)
        if (duplicate) return AppResult.Success(0)
        val previousTotal = gamificationDao.sumXp()
        if (previousTotal > Long.MAX_VALUE - xpAmount) {
            return error(AppConstants.ErrorCode.VALIDATION, "Tổng XP vượt giới hạn.")
        }
        val entry = XpLedgerEntity(sourceType = sourceType, sourceRefUid = ref, xpAmount = xpAmount, createdAt = now)
        gamificationDao.insertXp(entry)
        val total = previousTotal + xpAmount
        val progress = LevelCalculator.calculate(total, thresholds())
        val (current, longest) = streak(now)
        val version = outboxDao.nextVersion(AppConstants.SyncEntity.PROFILE, profile.userUid, profile.rowVersion)   // D2
        profileDao.updateXp(profile.userUid, total, progress.level, current, maxOf(longest, profile.longestStreak), now, version)
        outboxDao.enqueue(AppConstants.SyncEntity.XP, entry.uid, 1, now)
        outboxDao.enqueue(AppConstants.SyncEntity.PROFILE, profile.userUid, version, now)
        rewards.seedIfEmpty()
        rewards.unlockThroughLevel(progress.level, now)
        return AppResult.Success(xpAmount)
    }

    suspend fun hasXpOnDay(type: String, ref: String, now: Long): Boolean {
        val day = DateUtils.toVnDate(now)
        val start = day.atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli()
        return gamificationDao.hasXpBetween(type, ref, start, end)
    }

    /**
     * Sau trang pull `xp` (11 Mục 3.1): tính lại `total_xp` / `level` / streak từ `xp_ledger`. Số của server ⇒ KHÔNG Outbox,
     * giữ `row_version` và `updated_at` (không tạo bản sửa giả). Gọi trong transaction của trang pull.
     */
    suspend fun recalculateFromLedger(now: Long) {
        check(db.inTransaction()) { "Tính lại XP phải nằm trong transaction Room." }
        val profile = profileDao.get() ?: return
        val total = gamificationDao.sumXp()
        val progress = LevelCalculator.calculate(total, thresholds())
        val (current, longest) = streak(now)
        profileDao.updateXp(profile.userUid, total, progress.level, current, maxOf(longest, profile.longestStreak),
            profile.updatedAt, profile.rowVersion)
    }

    /** Ngày hôm qua vẫn giữ chuỗi đến hết hôm nay; nghỉ trọn một ngày thì chuỗi về 0. */
    suspend fun streak(now: Long): Pair<Int, Int> {
        val today = DateUtils.toVnDate(now)
        val dates = gamificationDao.getActiveDates().map(LocalDate::parse).filter { it <= today }
        var run = 0
        var longest = 0
        var previous: LocalDate? = null
        for (date in dates) {
            run = if (previous?.plusDays(1) == date) run + 1 else 1
            longest = maxOf(longest, run)
            previous = date
        }
        val current = if (previous == today || previous == today.minusDays(1)) run else 0
        return current to longest
    }

    suspend fun thresholds(): List<Long> {
        val raw = configDao.get(AppConstants.ConfigKey.XP_LEVEL_THRESHOLDS)?.settingValue
        val parsed = raw?.let { runCatching { AppJson.decodeFromString<List<Long>>(it) }.getOrNull() }
        return LevelCalculator.thresholdsOrDefault(parsed.orEmpty())
    }


    private fun error(code: String, message: String) = AppResult.Error(code, message)
}
