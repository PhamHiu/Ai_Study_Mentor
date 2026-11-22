package com.aistudymentor.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.remote.api.LeaderboardApi
import com.aistudymentor.utils.safeApiCall
import com.aistudymentor.data.local.entity.UserLevelRewardEntity
import com.aistudymentor.data.local.dao.ConfigDao
import com.aistudymentor.data.local.dao.GamificationDao
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.dao.ProfileDao
import com.aistudymentor.data.remote.dto.config.LevelRewardDto
import com.aistudymentor.data.remote.dto.gamification.LeaderboardDto
import com.aistudymentor.data.remote.dto.gamification.XpStatusDto
import com.aistudymentor.data.remote.dto.record.UserRewardDto
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.*
import java.time.Clock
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
) : IGamificationRepository, IRewardAvatarRepository, IChatXpRepository {

    @Inject constructor(
        db: AppDatabase, gamificationDao: GamificationDao, profileDao: ProfileDao,
        configDao: ConfigDao, outboxDao: OutboxDao, syncScheduler: SyncScheduler
    ) : this(db, gamificationDao, profileDao, configDao, outboxDao, Clock.systemUTC(), syncScheduler::enqueue)

    /** F37 — Hilt gán qua field (giữ nguyên 2 constructor cho các test sẵn có); test bảng xếp hạng tự gán. */
    @Inject lateinit var leaderboardApi: LeaderboardApi

    private val xpTransactions = GamificationTransactions(db, gamificationDao, profileDao, configDao, outboxDao)
    private val rewardTransactions = RewardCatalogTransactions(db, gamificationDao, outboxDao)

    override suspend fun addXp(sourceType: String, sourceRefUid: String, xpAmount: Int): AppResult<Int> {
        if (sourceType !in AppConstants.XpSourceType.ALL || !validUid(sourceRefUid) || xpAmount < 0) {
            return error(AppConstants.ErrorCode.VALIDATION, "Nguồn, UUID hoặc số XP không hợp lệ.")
        }
        val ref = UUID.fromString(sourceRefUid).toString()
        val result = guarded {
            db.withTransaction { xpTransactions.grant(sourceType, ref, xpAmount, clock.millis()) }
        }
        if (result is AppResult.Success && result.data > 0) enqueueAfterCommit()
        return result
    }

    override suspend fun settleAttemptXp(
        attemptLocalId: Long, sourceType: String, xpAmount: Int
    ): AppResult<Int> {
        if (attemptLocalId <= 0 || xpAmount < 0 || sourceType !in setOf(
                AppConstants.XpSourceType.QUIZ, AppConstants.XpSourceType.PRACTICE, AppConstants.XpSourceType.RETAKE
            )) return error(AppConstants.ErrorCode.VALIDATION, "Nguồn hoặc số XP bài làm không hợp lệ.")
        var changed = false
        val result = guarded {
            db.withTransaction {
                val attempts = db.attemptDao()
                val attempt = attempts.getAttempt(attemptLocalId)
                    ?: return@withTransaction error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy lượt làm bài.")
                if (attempt.status != AppConstants.AttemptStatus.DONE || attempt.completedAt == null) {
                    return@withTransaction error(AppConstants.ErrorCode.VALIDATION, "Bài làm chưa được nộp.")
                }
                // Kết quả đã chốt (kể cả 0) luôn được trả lại; không thử cộng lại vào ngày khác.
                attempt.xpEarned?.let { return@withTransaction AppResult.Success(it) }
                val quiz = db.gameDao().getQuiz(attempt.quizLocalId)
                    ?: return@withTransaction error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy bài kiểm tra.")
                val game = db.gameDao().getGame(quiz.gameLocalId)
                    ?: return@withTransaction error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy trò chơi.")
                val expectedSource = when {
                    !attempt.isXpRewarded -> AppConstants.XpSourceType.RETAKE
                    game.gameMode == AppConstants.GameMode.PRACTICE -> AppConstants.XpSourceType.PRACTICE
                    else -> AppConstants.XpSourceType.QUIZ
                }
                if (sourceType != expectedSource) {
                    return@withTransaction error(AppConstants.ErrorCode.VALIDATION, "Nguồn XP không khớp lượt làm bài.")
                }
                val ref = if (sourceType == AppConstants.XpSourceType.RETAKE) quiz.uid else attempt.uid
                if (!validUid(ref)) return@withTransaction error(AppConstants.ErrorCode.VALIDATION, "UUID bài làm không hợp lệ.")
                val now = clock.millis()
                when (val granted = xpTransactions.grant(sourceType, UUID.fromString(ref).toString(), xpAmount, now)) {
                    is AppResult.Error -> granted
                    is AppResult.Success -> {
                        // XP + hồ sơ + reward + xp_earned + các Outbox commit/rollback cùng nhau.
                        val version = outboxDao.nextVersion(AppConstants.SyncEntity.ATTEMPT, attempt.uid, attempt.rowVersion)   // D2
                        val settled = attempt.copy(xpEarned = granted.data, rowVersion = version)
                        attempts.updateAttempt(settled)
                        outboxDao.enqueue(AppConstants.SyncEntity.ATTEMPT, settled.uid, settled.rowVersion, now)
                        changed = true
                        granted
                    }
                }
            }
        }
        if (result is AppResult.Success && changed) enqueueAfterCommit()
        return result
    }

    override suspend fun hasXpToday(sourceType: String, sourceRefUid: String): Boolean {
        if (sourceType !in AppConstants.XpSourceType.ALL || !validUid(sourceRefUid)) return false
        return xpTransactions.hasXpOnDay(sourceType, UUID.fromString(sourceRefUid).toString(), clock.millis())
    }

    override fun observeXpStatus(): Flow<XpStatusDto?> = combine(
        db.invalidationTracker.createFlow("users", "xp_ledger", "app_settings"),
        vietnamDayChanges()
    ) { _, _ -> Unit }.map {
        // Đọc một snapshot nhất quán, không trộn profile cũ với ledger mới.
        db.withTransaction {
            val profile = profileDao.get() ?: return@withTransaction null
            val total = gamificationDao.sumXp()
            val progress = LevelCalculator.calculate(total, xpTransactions.thresholds())
            val now = clock.millis()
            val (current, longest) = xpTransactions.streak(now)
            val monday = DateUtils.toVnDate(now).with(
                java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
            val weekly = gamificationDao.sumXpBetween(
                monday.atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli(),
                monday.plusWeeks(1).atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli())
            XpStatusDto(total, progress.level, progress.currentLevelMinXp, progress.nextLevelMinXp,
                current, maxOf(longest, profile.longestStreak), weekly)
        }
    }.distinctUntilChanged()

    override fun observeMessageXp(conversationLocalId: Long): Flow<Map<String, Long>> =
        if (conversationLocalId <= 0) flowOf(emptyMap()) else
            gamificationDao.observeChatMessageXp(conversationLocalId)
                .map { rows -> rows.associate { it.messageUid to it.xpAmount } }
                .distinctUntilChanged()

    private fun vietnamDayChanges() = flow {
        while (true) {
            emit(Unit)
            val now = clock.millis()
            val next = DateUtils.toVnDate(now).plusDays(1).atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli()
            delay((next - now).coerceAtLeast(1))
        }
    }

    private data class RewardSnapshot(val catalog: List<LevelRewardDto>, val userRewards: List<UserRewardDto>)

    /** Theo dõi cả profile đến muộn, XP/config mới và danh mục mới; không dùng cờ initialized trong RAM. */
    private fun rewardSnapshots(): Flow<RewardSnapshot> =
        db.invalidationTracker.createFlow("users", "xp_ledger", "app_settings", "level_rewards", "user_level_rewards")
            .map {
                var opened = 0
                val snapshot = db.withTransaction {
                    if (profileDao.get() == null) return@withTransaction RewardSnapshot(emptyList(), emptyList())
                    rewardTransactions.seedIfEmpty()
                    val level = LevelCalculator.calculate(gamificationDao.sumXp(), xpTransactions.thresholds()).level
                    opened = rewardTransactions.unlockThroughLevel(level, clock.millis())
                    RewardSnapshot(
                        gamificationDao.getRewardsThroughLevel(Int.MAX_VALUE).map { row ->
                            LevelRewardDto(row.rewardId, row.levelRequired, row.rewardName,
                                row.description, row.rewardType, row.rewardValue)
                        },
                        gamificationDao.getUserRewards().map { row -> row.toDto() }
                    )
                }
                if (opened > 0) enqueueAfterCommit()
                snapshot
            }.distinctUntilChanged()

    override fun observeRewards(): Flow<List<LevelRewardDto>> =
        rewardSnapshots().map { it.catalog }.distinctUntilChanged()

    override fun observeUserRewards(): Flow<List<UserRewardDto>> =
        rewardSnapshots().map { it.userRewards }.distinctUntilChanged()

    override suspend fun claimReward(rewardId: Long): AppResult<UserRewardDto> {
        var changed = false
        val result = guarded {
            db.withTransaction {
                if (profileDao.get() == null) return@withTransaction error(AppConstants.ErrorCode.NO_DATA, "Chưa có hồ sơ học tập.")
                rewardTransactions.seedIfEmpty()
                val reward = gamificationDao.findReward(rewardId)
                    ?: return@withTransaction error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy phần thưởng.")
                val existing = gamificationDao.findUserReward(rewardId)
                if (existing?.status == AppConstants.RewardStatus.CLAIMED) {
                    return@withTransaction AppResult.Success(existing.toDto())
                }
                if (existing != null && existing.status != AppConstants.RewardStatus.UNCLAIMED) {
                    return@withTransaction error(AppConstants.ErrorCode.VALIDATION, "Trạng thái phần thưởng không hợp lệ.")
                }
                if (Achievement.isAchievement(reward.rewardType, reward.rewardValue)) {
                    return@withTransaction error(AppConstants.ErrorCode.FORBIDDEN, "Huy hiệu được tự trao khi đủ thành tích.")
                }
                val level = LevelCalculator.calculate(gamificationDao.sumXp(), xpTransactions.thresholds()).level
                if (existing == null && reward.levelRequired > level) {
                    return@withTransaction error(AppConstants.ErrorCode.FORBIDDEN, "Phần thưởng chưa mở khóa.")
                }
                val now = clock.millis()
                // Caller có thể nhận trực tiếp trước khi màn danh mục được mở.
                rewardTransactions.unlockThroughLevel(level, now)
                val unlocked = checkNotNull(gamificationDao.findUserReward(rewardId))
                val claimed = unlocked.copy(status = AppConstants.RewardStatus.CLAIMED, claimedAt = now,
                    rowVersion = outboxDao.nextVersion(AppConstants.SyncEntity.USER_REWARD, unlocked.uid, unlocked.rowVersion))   // D2
                gamificationDao.updateUserReward(claimed)
                outboxDao.enqueue(AppConstants.SyncEntity.USER_REWARD, claimed.uid, claimed.rowVersion, now)
                changed = true
                AppResult.Success(claimed.toDto())
            }
        }
        if (result is AppResult.Success && changed) enqueueAfterCommit()
        return result
    }

    override suspend fun equipAvatar(rewardId: Long?): AppResult<Unit> {
        if (rewardId != null && rewardId <= 0) {
            return error(AppConstants.ErrorCode.VALIDATION, "Phần thưởng không hợp lệ.")
        }
        var changed = false
        val result = guarded {
            db.withTransaction {
                val profile = profileDao.get()
                    ?: return@withTransaction error(AppConstants.ErrorCode.NO_DATA, "Chưa có hồ sơ học tập.")
                val uri = if (rewardId == null) null else {
                    val reward = gamificationDao.findReward(rewardId)
                        ?: return@withTransaction error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy phần thưởng.")
                    val avatar = RewardAvatar.fromValue(reward.rewardValue)
                    if (reward.rewardType != "avatar" || avatar == null) {
                        return@withTransaction error(AppConstants.ErrorCode.VALIDATION, "Avatar này chưa được hỗ trợ.")
                    }
                    if (gamificationDao.findUserReward(rewardId)?.status != AppConstants.RewardStatus.CLAIMED) {
                        return@withTransaction error(AppConstants.ErrorCode.FORBIDDEN, "Hãy nhận avatar trước khi sử dụng.")
                    }
                    avatar.uri
                }
                if (profile.urlAvt == uri) return@withTransaction AppResult.Success(Unit)
                val now = clock.millis()
                val version = outboxDao.nextVersion(AppConstants.SyncEntity.PROFILE, profile.userUid, profile.rowVersion)   // D2
                // Chỉ sửa avatar: giữ tên, môn học, XP, cấp và streak của A/B/C/D.
                profileDao.updateAvatar(profile.userUid, uri, now, version)
                outboxDao.enqueue(AppConstants.SyncEntity.PROFILE, profile.userUid, version, now)
                changed = true
                AppResult.Success(Unit)
            }
        }
        if (result is AppResult.Success && changed) enqueueAfterCommit()
        return result
    }

    /** `GET /leaderboard` (F37): cần mạng, không lưu Room (09 Mục 4.2). Mất mạng / 429 ⇒ NETWORK. */
    override suspend fun getLeaderboard(): AppResult<LeaderboardDto> {
        if (!::leaderboardApi.isInitialized) return error(AppConstants.ErrorCode.NO_DATA, "Chưa cấu hình bảng xếp hạng.")
        return safeApiCall { leaderboardApi.getLeaderboard() }
    }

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
