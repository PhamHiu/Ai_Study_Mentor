package com.aistudymentor.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.ConfigDao
import com.aistudymentor.data.local.dao.GamificationDao
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.dao.ProfileDao
import com.aistudymentor.data.local.entity.UserLevelRewardEntity
import com.aistudymentor.data.local.entity.XpLedgerEntity
import com.aistudymentor.data.remote.dto.config.LevelRewardDto
import com.aistudymentor.data.remote.dto.gamification.LeaderboardDto
import com.aistudymentor.data.remote.dto.gamification.XpStatusDto
import com.aistudymentor.data.remote.dto.record.UserRewardDto
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.*
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

/** Ghi Room + Outbox nguyên tử (06, Mục 5.1/6.1). Không gọi Repository khác hay server. */
@Singleton
class GamificationRepositoryImpl internal constructor(
    private val db: AppDatabase,
    private val gamificationDao: GamificationDao,
    private val profileDao: ProfileDao,
    private val configDao: ConfigDao,
    private val outboxDao: OutboxDao,
    private val clock: Clock,
    private val scheduleSync: () -> Unit
) : IGamificationRepository {

    @Inject constructor(
        db: AppDatabase, gamificationDao: GamificationDao, profileDao: ProfileDao,
        configDao: ConfigDao, outboxDao: OutboxDao, syncScheduler: SyncScheduler
    ) : this(db, gamificationDao, profileDao, configDao, outboxDao, Clock.systemUTC(), syncScheduler::enqueue)

    override suspend fun addXp(sourceType: String, sourceRefUid: String, xpAmount: Int): AppResult<Int> {
        if (sourceType !in AppConstants.XpSourceType.ALL || !validUid(sourceRefUid) || xpAmount < 0) {
            return error(AppConstants.ErrorCode.VALIDATION, "Nguồn, UUID hoặc số XP không hợp lệ.")
        }
        val ref = UUID.fromString(sourceRefUid).toString()
        val result = guarded {
            db.withTransaction {
                val profile = profileDao.get()
                    ?: return@withTransaction error(AppConstants.ErrorCode.NO_DATA, "Chưa có hồ sơ học tập.")
                if (xpAmount == 0) return@withTransaction AppResult.Success(0)
                // Lấy thời điểm SAU KHI chiếm transaction, tránh xếp hàng qua nửa đêm bị tính sai ngày.
                val now = clock.millis()
                val daily = sourceType == AppConstants.XpSourceType.REVIEW || sourceType == AppConstants.XpSourceType.RETAKE
                val duplicate = if (daily) hasXpOnDay(sourceType, ref, now)
                    else gamificationDao.hasXp(sourceType, ref)
                if (duplicate) return@withTransaction AppResult.Success(0)

                val previousTotal = gamificationDao.sumXp()
                if (previousTotal > Long.MAX_VALUE - xpAmount) {
                    return@withTransaction error(AppConstants.ErrorCode.VALIDATION, "Tổng XP vượt giới hạn.")
                }
                val entry = XpLedgerEntity(sourceType = sourceType, sourceRefUid = ref,
                    xpAmount = xpAmount, createdAt = now)
                gamificationDao.insertXp(entry)
                val total = previousTotal + xpAmount
                val progress = LevelCalculator.calculate(total, thresholds())
                val (current, longest) = streak(now)
                profileDao.updateXp(profile.userUid, total, progress.level, current,
                    maxOf(longest, profile.longestStreak), now)
                outboxDao.enqueue(AppConstants.SyncEntity.XP, entry.uid, 1, now)
                outboxDao.enqueue(AppConstants.SyncEntity.PROFILE, profile.userUid, Math.addExact(profile.rowVersion, 1), now)
                for (reward in gamificationDao.getRewardsThroughLevel(progress.level)) {
                    if (gamificationDao.findUserReward(reward.rewardId) == null) {
                        val unlocked = UserLevelRewardEntity(rewardId = reward.rewardId,
                            status = AppConstants.RewardStatus.UNCLAIMED, unlockedAt = now)
                        gamificationDao.insertUserReward(unlocked)
                        outboxDao.enqueue(AppConstants.SyncEntity.USER_REWARD, unlocked.uid, 1, now)
                    }
                }
                AppResult.Success(xpAmount)
            }
        }
        if (result is AppResult.Success && result.data > 0) enqueueAfterCommit()
        return result
    }

    override suspend fun hasXpToday(sourceType: String, sourceRefUid: String): Boolean {
        if (sourceType !in AppConstants.XpSourceType.ALL || !validUid(sourceRefUid)) return false
        return hasXpOnDay(sourceType, UUID.fromString(sourceRefUid).toString(), clock.millis())
    }

    private suspend fun hasXpOnDay(type: String, ref: String, now: Long): Boolean {
        val day = DateUtils.toVnDate(now)
        val start = day.atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli()
        return gamificationDao.hasXpBetween(type, ref, start, end)
    }

    /** Ngày hôm qua vẫn giữ chuỗi đến hết hôm nay; nghỉ trọn một ngày thì chuỗi về 0. */
    private suspend fun streak(now: Long): Pair<Int, Int> {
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

    private suspend fun thresholds(): List<Long> {
        val raw = configDao.get(AppConstants.ConfigKey.XP_LEVEL_THRESHOLDS)?.settingValue
        val parsed = raw?.let { runCatching { AppJson.decodeFromString<List<Long>>(it) }.getOrNull() }
        return LevelCalculator.thresholdsOrDefault(parsed.orEmpty())
    }

    override fun observeXpStatus(): Flow<XpStatusDto?> = combine(
        db.invalidationTracker.createFlow("users", "xp_ledger", "app_settings"),
        vietnamDayChanges()
    ) { _, _ -> Unit }.map {
        // Đọc một snapshot nhất quán, không trộn profile cũ với ledger mới.
        db.withTransaction {
            val profile = profileDao.get() ?: return@withTransaction null
            val total = gamificationDao.sumXp()
            val progress = LevelCalculator.calculate(total, thresholds())
            val (current, longest) = streak(clock.millis())
            XpStatusDto(total, progress.level, progress.currentLevelMinXp, progress.nextLevelMinXp,
                current, maxOf(longest, profile.longestStreak))
        }
    }.distinctUntilChanged()

    private fun vietnamDayChanges() = flow {
        while (true) {
            emit(Unit)
            val now = clock.millis()
            val next = DateUtils.toVnDate(now).plusDays(1).atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli()
            delay((next - now).coerceAtLeast(1))
        }
    }

    override fun observeRewards(): Flow<List<LevelRewardDto>> =
        gamificationDao.observeLevelRewards().map { rows -> rows.map {
            LevelRewardDto(it.rewardId, it.levelRequired, it.rewardName, it.description, it.rewardType, it.rewardValue)
        } }

    override fun observeUserRewards(): Flow<List<UserRewardDto>> =
        gamificationDao.observeUserRewards().map { rows -> rows.map { it.toDto() } }

    override suspend fun claimReward(rewardId: Long): AppResult<UserRewardDto> {
        var changed = false
        val result = guarded {
            db.withTransaction {
                gamificationDao.findReward(rewardId)
                    ?: return@withTransaction error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy phần thưởng.")
                val unlocked = gamificationDao.findUserReward(rewardId)
                    ?: return@withTransaction error(AppConstants.ErrorCode.FORBIDDEN, "Phần thưởng chưa mở khóa.")
                if (unlocked.status == AppConstants.RewardStatus.CLAIMED) {
                    return@withTransaction AppResult.Success(unlocked.toDto())
                }
                if (unlocked.status != AppConstants.RewardStatus.UNCLAIMED) {
                    return@withTransaction error(AppConstants.ErrorCode.VALIDATION, "Trạng thái phần thưởng không hợp lệ.")
                }
                val now = clock.millis()
                val claimed = unlocked.copy(status = AppConstants.RewardStatus.CLAIMED,
                    claimedAt = now, rowVersion = Math.addExact(unlocked.rowVersion, 1))
                gamificationDao.updateUserReward(claimed)
                outboxDao.enqueue(AppConstants.SyncEntity.USER_REWARD, claimed.uid, claimed.rowVersion, now)
                changed = true
                AppResult.Success(claimed.toDto())
            }
        }
        if (result is AppResult.Success && changed) enqueueAfterCommit()
        return result
    }

    override suspend fun getLeaderboard(): AppResult<LeaderboardDto> =
        error(AppConstants.ErrorCode.NO_DATA, "Bảng xếp hạng chưa có ở giai đoạn demo.")

    private fun UserLevelRewardEntity.toDto() = UserRewardDto(
        rewardId, status, DateUtils.toIso(unlockedAt), claimedAt?.let(DateUtils::toIso)
    )

    private fun validUid(value: String): Boolean =
        runCatching { UUID.fromString(value).toString().equals(value, ignoreCase = true) }.getOrDefault(false)

    private fun error(code: String, message: String) = AppResult.Error(code, message)

    private suspend fun <T> guarded(block: suspend () -> AppResult<T>): AppResult<T> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("Gamification", "Giao dịch Room thất bại", e)
        error(AppConstants.ErrorCode.UNKNOWN, "Không thể lưu dữ liệu học tập. Vui lòng thử lại.")
    }

    private fun enqueueAfterCommit() {
        try {
            scheduleSync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Dữ liệu đã commit và còn Outbox; lỗi hẹn nền không biến lần cộng thành thất bại.
            Log.w("Gamification", "Dữ liệu đã lưu, chưa hẹn được đồng bộ nền", e)
        }
    }
}
