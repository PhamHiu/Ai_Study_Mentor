package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.usecase.gamification.GetRewardsUseCase
import com.aistudymentor.usecase.gamification.RewardAvailability
import com.aistudymentor.utils.*
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Hồ sơ thường, không chạy FakeDataSeeder/Supabase và không đụng DB demo trên thiết bị. */
class RewardCatalogIntegrationTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: GamificationRepositoryImpl
    private val scheduled = AtomicInteger()
    private val now = Instant.parse("2026-11-16T05:00:00Z").toEpochMilli()
    private val clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)
    private val accountUid = UUID.randomUUID().toString()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
        repo = repository()
    }
    @After fun tearDown() { db.close() }

    @Test fun normalFreshAccountGetsCatalogWithoutFakeXpOrRewards(): Unit = runBlocking {
        val profile = profile()
        val rewards = repo.observeRewards().first()
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), rewards.map { it.rewardId })
        assertEquals(listOf(2, 3, 4, 5, 6), rewards.map { it.levelRequired })
        assertEquals("avatar_owl", rewards.first().rewardValue) // giữ ID/value của bản đã phát hành
        assertEquals(profile, db.profileDao().get())
        assertEquals(0L, db.gamificationDao().sumXp())
        assertTrue(repo.observeUserRewards().first().isEmpty())
        assertEquals(0, db.outboxDao().countPending())
        assertEquals(0, scheduled.get())
    }

    @Test fun repeatReadsAndNewRepositoryDoNotDuplicateOrResetClaims(): Unit = runBlocking {
        val profile = profile()
        ledger(300)
        val claimed = UserLevelRewardEntity(uid = UUID.randomUUID().toString(), rewardId = 1,
            status = "claimed", unlockedAt = now - 1000, claimedAt = now - 500, rowVersion = 7)
        val id = db.gamificationDao().insertUserReward(claimed)
        db.outboxDao().enqueue("user_reward", claimed.uid, 7, now - 500)
        val first = GetRewardsUseCase(repo)().first()
        assertEquals(RewardAvailability.CLAIMED, first[0].availability)
        assertEquals(RewardAvailability.AVAILABLE, first[1].availability)
        assertTrue(first.drop(2).all { it.availability == RewardAvailability.LOCKED })
        val owned = db.gamificationDao().getUserRewards()
        repeat(3) {
            assertEquals(first, GetRewardsUseCase(repository())().first())
            assertEquals(owned, db.gamificationDao().getUserRewards())
        }
        assertEquals(claimed.copy(localId = id), db.gamificationDao().findUserReward(1))
        assertEquals(7, db.outboxDao().find("user_reward", claimed.uid)!!.queuedVersion)
        assertEquals(5, db.gamificationDao().countLevelRewards())
        assertEquals(2, db.outboxDao().countPending()) // một claimed cũ + một mở mới
        assertEquals(profile, db.profileDao().get())
        assertEquals(300L, db.gamificationDao().sumXp())
        assertEquals(1, scheduled.get())
    }

    @Test fun userRewardsReadAlsoInitializesAndBackfillsMissingUnlockedRows(): Unit = runBlocking {
        val profile = profile()
        ledger(300)
        assertEquals(listOf(1L, 2L), repo.observeUserRewards().first().map { it.rewardId })
        assertEquals(5, db.gamificationDao().countLevelRewards())
        assertEquals(profile, db.profileDao().get())
        assertEquals(2, db.outboxDao().countPending())
    }

    @Test fun cachedProfileLevelCannotUnlockWithoutLedgerXp(): Unit = runBlocking {
        val profile = profile(totalXp = 9999, level = 99)
        val rows = GetRewardsUseCase(repo)().first()
        assertEquals(5, rows.size)
        assertTrue(rows.all { it.availability == RewardAvailability.LOCKED })
        assertEquals("FORBIDDEN", (repo.claimReward(1) as AppResult.Error).code)
        assertEquals(profile, db.profileDao().get())
        assertEquals(0, db.outboxDao().countPending())
    }

    @Test fun existingPartialOrServerCatalogIsNotFilledOrOverwritten(): Unit = runBlocking {
        profile()
        val custom = LevelRewardEntity(900, 1, "Thưởng cấu hình", "Giữ nội dung server", "theme", "server_theme")
        db.gamificationDao().upsertLevelRewards(listOf(custom))
        val rows = repo.observeRewards().first()
        assertEquals(listOf(900L), rows.map { it.rewardId })
        assertEquals(custom, db.gamificationDao().findReward(900))
        assertNull(db.gamificationDao().findReward(1))
        assertEquals(1, db.gamificationDao().countLevelRewards())
        assertEquals("unclaimed", db.gamificationDao().findUserReward(900)!!.status)
    }

    @Test fun profileArrivingAfterSubscriptionTriggersBootstrap(): Unit = runBlocking {
        assertTrue(repo.observeRewards().first().isEmpty())
        assertEquals(0, db.gamificationDao().countLevelRewards())
        withTimeout(5000) {
            val ready = CompletableDeferred<Unit>()
            val loaded = async {
                repo.observeRewards().onEach { if (it.isEmpty()) ready.complete(Unit) }.first { it.isNotEmpty() }
            }
            ready.await()
            profile()
            assertEquals(5, loaded.await().size)
        }
    }

    @Test fun configChangeUnlocksByActualThresholdsWithoutAnotherXpGrant(): Unit = runBlocking {
        val profile = profile()
        ledger(10)
        db.configDao().upsertAll(listOf(AppSettingEntity(AppConstants.ConfigKey.XP_LEVEL_THRESHOLDS, "[10,30]", now)))
        assertEquals(listOf(1L), repo.observeUserRewards().first().map { it.rewardId })
        withTimeout(5000) {
            val ready = CompletableDeferred<Unit>()
            val next = async {
                repo.observeUserRewards().onEach { if (it.size == 1) ready.complete(Unit) }.first { it.size == 2 }
            }
            ready.await()
            db.configDao().upsertAll(listOf(AppSettingEntity(AppConstants.ConfigKey.XP_LEVEL_THRESHOLDS, "[5,10]", now)))
            assertEquals(listOf(1L, 2L), next.await().map { it.rewardId })
        }
        assertEquals(10L, db.gamificationDao().sumXp())
        assertEquals(profile, db.profileDao().get())
    }

    @Test fun newEligibleCatalogEntryIsOpenedOnTheSameSubscription(): Unit = runBlocking {
        profile()
        repo.observeRewards().first()
        withTimeout(5000) {
            val ready = CompletableDeferred<Unit>()
            val opened = async {
                repo.observeUserRewards().onEach { if (it.isEmpty()) ready.complete(Unit) }
                    .first { rows -> rows.any { it.rewardId == 88L } }
            }
            ready.await()
            db.gamificationDao().upsertLevelRewards(listOf(LevelRewardEntity(88, 1, "Mới", null, "badge", "new")))
            assertEquals("unclaimed", opened.await().single().status)
        }
        assertEquals(6, db.gamificationDao().countLevelRewards())
        assertEquals(0L, db.gamificationDao().sumXp())
        assertEquals(1, db.outboxDao().countPending())
    }

    @Test fun catalogInsertFailureRollsBackAllEntriesAndCanRetry(): Unit = runBlocking {
        val profile = profile()
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_catalog BEFORE INSERT ON level_rewards WHEN NEW.reward_id = 3 " +
                "BEGIN SELECT RAISE(ABORT, 'test catalog failure'); END")
        try { repo.observeRewards().first(); fail("Cần truyền lỗi để UI thử lại") }
        catch (_: Exception) { /* Không trả danh sách trống giả khi Room lỗi. */ }
        assertEquals(0, db.gamificationDao().countLevelRewards())
        assertEquals(profile, db.profileDao().get())
        assertEquals(0, db.outboxDao().countPending())
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_catalog")
        assertEquals(5, repository().observeRewards().first().size)
    }

    @Test fun unlockOutboxFailureRollsBackBootstrapAndRetriesAtomically(): Unit = runBlocking {
        val profile = profile()
        ledger(300)
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_open_reward BEFORE INSERT ON outbox WHEN NEW.entity = 'user_reward' " +
                "BEGIN SELECT RAISE(ABORT, 'test reward failure'); END")
        try { repo.observeRewards().first(); fail("Cần rollback khi Outbox lỗi") }
        catch (_: Exception) { }
        assertEquals(0, db.gamificationDao().countLevelRewards())
        assertTrue(db.gamificationDao().getUserRewards().isEmpty())
        assertEquals(0, db.outboxDao().countPending())
        assertEquals(profile, db.profileDao().get())
        assertEquals(300L, db.gamificationDao().sumXp())
        assertEquals(0, scheduled.get())
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_open_reward")
        assertEquals(2, repository().observeUserRewards().first().size)
        assertEquals(2, db.outboxDao().countPending())
    }

    @Test fun concurrentReadersAndClaimsKeepOneCatalogAndOneOwnedRowPerReward(): Unit = runBlocking {
        profile()
        ledger(300)
        coroutineScope {
            List(12) { i -> async(Dispatchers.Default) {
                when (i % 3) {
                    0 -> assertEquals(5, repository().observeRewards().first().size)
                    1 -> assertEquals(2, repository().observeUserRewards().first().size)
                    else -> assertTrue(repository().claimReward(1) is AppResult.Success)
                }
            } }.awaitAll()
        }
        assertEquals(5, db.gamificationDao().countLevelRewards())
        val owned = db.gamificationDao().getUserRewards()
        assertEquals(listOf(1L, 2L), owned.map { it.rewardId })
        assertEquals("claimed", owned.first().status)
        assertEquals(1, owned.first().rowVersion)   // D2 (11 Mục 3.2): mở khóa (v1) chưa gửi ⇒ nhận vẫn giữ 1
        assertEquals(1, db.outboxDao().find("user_reward", owned.first().uid)!!.queuedVersion)
        assertEquals(2, db.outboxDao().countPending())
        assertTrue(scheduled.get() in 1..2)
    }

    @Test fun directClaimBackfillsEligibleRewardAndSurvivesRepositoryRecreation(): Unit = runBlocking {
        val profile = profile()
        ledger(100)
        val first = repo.claimReward(1) as AppResult.Success
        assertEquals("claimed", first.data.status)
        assertEquals(first.data, (repository().claimReward(1) as AppResult.Success).data)
        assertEquals(1, db.gamificationDao().findUserReward(1)!!.rowVersion)   // D2 (11 Mục 3.2): mở khóa (v1) chưa gửi ⇒ nhận vẫn giữ 1
        assertEquals(1, db.outboxDao().countPending())
        assertEquals(1, scheduled.get())
        assertEquals(profile, db.profileDao().get())
        assertEquals(100L, db.gamificationDao().sumXp())
        assertEquals("FORBIDDEN", (repo.claimReward(3) as AppResult.Error).code)
        assertEquals("NO_DATA", (repo.claimReward(999) as AppResult.Error).code)
    }

    @Test fun xpGrantBootstrapsDefaultCatalogInsideTheSameTransaction(): Unit = runBlocking {
        profile()
        assertEquals(100, (repo.addXp("quiz", UUID.randomUUID().toString(), 100) as AppResult.Success).data)
        assertEquals(5, db.gamificationDao().countLevelRewards())
        assertEquals("unclaimed", db.gamificationDao().findUserReward(1)!!.status)
        assertEquals(3, db.outboxDao().countPending()) // XP, profile, user_reward; không backup danh mục.
        assertEquals(100L, db.profileDao().get()!!.totalXp)
        assertEquals(2, db.profileDao().get()!!.level)
    }

    @Test fun zeroXpAndMissingProfileDoNotCreateCatalogOrUserRewards(): Unit = runBlocking {
        assertEquals("NO_DATA", (repo.claimReward(1) as AppResult.Error).code)
        assertTrue(repo.observeUserRewards().first().isEmpty())
        assertEquals(0, db.gamificationDao().countLevelRewards())
        profile()
        assertEquals(0, (repo.addXp("chat", UUID.randomUUID().toString(), 0) as AppResult.Success).data)
        assertEquals(0, db.gamificationDao().countLevelRewards())
        assertEquals(0, db.outboxDao().countPending())
    }

    @Test fun accountResetReloadsDefaultsAndDoesNotLeakPreviousClaimedState(): Unit = runBlocking {
        profile()
        ledger(100)
        repo.claimReward(1)
        assertEquals("claimed", db.gamificationDao().findUserReward(1)!!.status)
        db.clearAllTables() // mô phỏng quy trình A xóa DB khi đổi tài khoản; DB test riêng
        db.profileDao().insert(ProfileEntity(userUid = UUID.randomUUID().toString(),
            email = "other-account@example.com", updatedAt = now))
        assertTrue(GetRewardsUseCase(repository())().first().all { it.availability == RewardAvailability.LOCKED })
        assertTrue(db.gamificationDao().getUserRewards().isEmpty())
        assertEquals(0L, db.gamificationDao().sumXp())
    }

    @Test fun schedulerFailureKeepsOpenedRewardsAndOutbox(): Unit = runBlocking {
        profile()
        ledger(100)
        val failingScheduler = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(),
            db.configDao(), db.outboxDao(), clock) { error("scheduler unavailable") }
        assertEquals(1, failingScheduler.observeUserRewards().first().size)
        assertEquals(1, db.outboxDao().countPending())
        assertEquals("unclaimed", db.gamificationDao().findUserReward(1)!!.status)
    }

    private fun repository() = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(),
        db.configDao(), db.outboxDao(), clock) { scheduled.incrementAndGet() }

    private suspend fun profile(totalXp: Long = 0, level: Int = 1): ProfileEntity {
        val profile = ProfileEntity(userUid = accountUid, email = "normal-account@example.com",
            displayName = "Giữ tên người dùng", totalXp = totalXp, level = level, updatedAt = now)
        db.profileDao().insert(profile)
        return profile
    }
    private suspend fun ledger(amount: Int) {
        db.gamificationDao().insertXp(XpLedgerEntity(sourceType = "quiz",
            sourceRefUid = UUID.randomUUID().toString(), xpAmount = amount, createdAt = now))
    }
}
