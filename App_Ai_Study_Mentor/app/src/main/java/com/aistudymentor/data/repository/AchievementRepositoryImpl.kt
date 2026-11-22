package com.aistudymentor.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.LevelRewardEntity
import com.aistudymentor.data.local.entity.UserLevelRewardEntity
import com.aistudymentor.data.local.seed.DefaultAchievementCatalog
import com.aistudymentor.data.local.seed.DefaultRewardCatalog
import com.aistudymentor.data.remote.dto.gamification.AchievementDto
import com.aistudymentor.data.remote.integration.ai.AiPrompts
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.*
import java.text.Normalizer
import java.time.Clock
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

/** F36: đánh giá lại dữ liệu đã commit, tự trao một lần; không sửa luật XP/bài làm của B/C. */
@Singleton
class AchievementRepositoryImpl internal constructor(
    private val db: AppDatabase,
    private val clock: Clock,
    private val scheduleSync: () -> Unit
) : IAchievementRepository {
    @Inject constructor(db: AppDatabase, syncScheduler: SyncScheduler) :
        this(db, Clock.systemUTC(), syncScheduler::enqueue)

    override fun observeAchievements(): Flow<List<AchievementDto>> =
        db.invalidationTracker.createFlow("users", "xp_ledger", "messages", "conversations",
            "games", "quizzes", "questions", "quiz_attempts", "quiz_answers", "level_rewards", "user_level_rewards")
            .map {
                var changed = false
                val snapshot = db.withTransaction {
                    val profile = db.profileDao().get()
                        ?: return@withTransaction emptyList<AchievementDto>()
                    val dao = db.gamificationDao()
                    prepareCatalog()
                    val catalog = dao.getRewardsThroughLevel(Int.MAX_VALUE)
                        .filter { Achievement.isAchievement(it.rewardType, it.rewardValue) }
                    check(catalog.map { it.rewardValue }.distinct().size == catalog.size) {
                        "Danh mục có mã huy hiệu thành tích trùng."
                    }
                    val owned = dao.getUserRewards().associateBy { it.rewardId }
                    check(catalog.all { row ->
                        owned[row.rewardId]?.status.let { it == null || it == AppConstants.RewardStatus.CLAIMED ||
                            it == AppConstants.RewardStatus.UNCLAIMED }
                    }) { "Trạng thái huy hiệu không hợp lệ." }
                    val now = clock.millis()
                    val needed = catalog.filter { owned[it.rewardId]?.status != AppConstants.RewardStatus.CLAIMED }
                        .mapNotNull { Achievement.fromRewardValue(it.rewardValue) }.toSet()
                    val quizResults = if (Achievement.PERFECT in needed || Achievement.MATH_MASTER in needed)
                        db.attemptDao().getAchievementQuizResults(now) else emptyList()
                    val stats = AchievementStats(
                        longestStreak = if (Achievement.STREAK_7 in needed) maxOf(
                            profile.longestStreak.toLong().coerceAtLeast(0),
                            Achievement.longestStreak(dao.getAchievementXpDates(now))) else 0,
                        successfulQuestions = if (Achievement.QUESTIONS_100 in needed)
                            dao.countAchievementQuestions(now) else 0,
                        perfectQuizzes = quizResults.count { it.perfect }.toLong(),
                        mathQuizzes = quizResults.count { it.qualified && subjectKey(it.subject) == "math" }.toLong(),
                        nightXpEntries = if (Achievement.NIGHT_OWL in needed) dao.countAchievementNightXp(now) else 0,
                        subjects = if (Achievement.EXPLORER in needed)
                            db.conversationDao().getAchievementSubjects(now).mapNotNull(::subjectKey).distinct().size.toLong()
                            else 0
                    )
                    catalog.sortedBy { Achievement.fromRewardValue(it.rewardValue)!!.ordinal }.map { reward ->
                        val rule = checkNotNull(Achievement.fromRewardValue(reward.rewardValue))
                        var userReward = owned[reward.rewardId]
                        val progress = rule.progress(stats)
                        if (userReward?.status != AppConstants.RewardStatus.CLAIMED && progress >= rule.target) {
                            val earned = userReward?.let {
                                it.copy(status = AppConstants.RewardStatus.CLAIMED, claimedAt = now,
                                    rowVersion = db.outboxDao().nextVersion(AppConstants.SyncEntity.USER_REWARD, it.uid, it.rowVersion))   // D2
                            }
                                ?: UserLevelRewardEntity(rewardId = reward.rewardId,
                                    status = AppConstants.RewardStatus.CLAIMED, unlockedAt = now, claimedAt = now)
                            if (userReward == null) dao.insertUserReward(earned) else dao.updateUserReward(earned)
                            db.outboxDao().enqueue(AppConstants.SyncEntity.USER_REWARD, earned.uid, earned.rowVersion, now)
                            userReward = earned
                            changed = true
                        }
                        val earned = userReward?.takeIf { it.status == AppConstants.RewardStatus.CLAIMED }
                        AchievementDto(reward.rewardId, rule.rewardValue, reward.rewardName, rule.condition,
                            if (earned != null) rule.target else progress, rule.target,
                            earned?.let { DateUtils.toIso(it.claimedAt ?: it.unlockedAt) })
                    }
                }
                if (changed) enqueueAfterCommit()
                snapshot
            }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /**
     * Nâng cấp dữ liệu danh mục mặc định 5 mục lên thêm F36; không đổi schema.
     * Chỉ nhận diện bộ ID/type/value/level mặc định đầy đủ. Catalog một phần/custom/server được giữ nguyên.
     * Catalog server có mã F36 hợp lệ vẫn được đánh giá theo chính ID của server.
     */
    private suspend fun prepareCatalog() {
        val dao = db.gamificationDao()
        RewardCatalogTransactions(db, dao, db.outboxDao()).seedIfEmpty()
        val current = dao.getRewardsThroughLevel(Int.MAX_VALUE)
        val byId = current.associateBy { it.rewardId }
        val expected = (DefaultRewardCatalog.entries + DefaultAchievementCatalog.entries).associateBy { it.rewardId }
        fun sameValue(a: LevelRewardEntity?, b: LevelRewardEntity) =
            a?.rewardType == b.rewardType && a.rewardValue == b.rewardValue && a.levelRequired == b.levelRequired
        if (DefaultRewardCatalog.entries.all { sameValue(byId[it.rewardId], it) } &&
            current.all { row -> expected[row.rewardId]?.let { sameValue(row, it) } == true }) {
            dao.insertDefaultLevelRewards(DefaultAchievementCatalog.entries.filter { it.rewardId !in byId })
        }
    }

    /** Dùng parser nhãn môn thuần của B, không gọi AI; giữ môn chuyên ngành, gom khác biệt chữ hoa/khoảng trắng. */
    private fun subjectKey(raw: String?): String? {
        val label = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val canonical = AiPrompts.canonicalSubjectLabel(label) ?: label
        val key = Normalizer.normalize(canonical, Normalizer.Form.NFKC)
            .trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
        return key.takeUnless { it == AppConstants.Subject.OTHER.lowercase(Locale.ROOT) }
    }

    private fun enqueueAfterCommit() {
        try { scheduleSync() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            Log.w("Achievement", "Đã lưu huy hiệu và Outbox, chưa hẹn được backup.", e)
        }
    }
}
