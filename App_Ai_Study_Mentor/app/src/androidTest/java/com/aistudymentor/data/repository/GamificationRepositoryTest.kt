package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.utils.*
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** SQLite/Room thật; chỉ clock và việc hẹn backup được thay thế. Không truy cập DB dữ liệu demo. */
class GamificationRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: GamificationRepositoryImpl
    private val clock = MutableClock()
    private var scheduled = 0
    private var failSchedule = false
    private val userUid = UUID.randomUUID().toString()

    @Before fun setUp() = runBlocking {
        clock.now = Instant.parse("2026-11-15T05:00:00Z")
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java
        ).build()
        repo = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(),
            db.configDao(), db.outboxDao(), clock) {
            if (failSchedule) error("scheduler unavailable")
            scheduled++
        }
        db.profileDao().insert(ProfileEntity(userUid = userUid, email = "d-test@example.com",
            displayName = "Giữ nguyên tên", updatedAt = clock.millis()))
        db.gamificationDao().upsertLevelRewards(listOf(
            LevelRewardEntity(1, 2, "Avatar", null, "avatar", "owl"),
            LevelRewardEntity(2, 3, "Theme", null, "theme", "ocean"),
            LevelRewardEntity(3, 5, "Badge", null, "badge", "star")
        ))
    }

    @After fun tearDown() { db.close() }

    @Test fun grantsXpUpdatesProfileAndOutboxThenUnlocksRewards() = runBlocking {
        val ref = uid()
        assertEquals(300, awarded(repo.addXp("quiz", ref, 300)))
        val profile = db.profileDao().get()!!
        assertEquals(300L, db.gamificationDao().sumXp())
        assertEquals(300L, profile.totalXp)
        assertEquals(3, profile.level)
        assertEquals(1, profile.currentStreak)
        assertEquals(2, profile.rowVersion)
        assertEquals("Giữ nguyên tên", profile.displayName)
        assertEquals(2, repo.observeUserRewards().first().size)
        assertEquals(4, db.outboxDao().countPending()) // XP + profile + 2 reward
        assertEquals(2, db.outboxDao().find("profile", userUid)!!.queuedVersion)
        assertEquals(1, scheduled)
        val status = withTimeout(5000) { repo.observeXpStatus().first() }!!
        assertEquals(300L, status.totalXp)
        assertEquals(250L, status.currentLevelMinXp)
        assertEquals(500L, status.nextLevelMinXp)
        assertEquals(3, repo.observeRewards().first().size)
    }

    @Test fun concurrentRetriesOnlyGrantOnce() = runBlocking {
        val ref = uid()
        val results = coroutineScope {
            (1..20).map { async(Dispatchers.Default) { awarded(repo.addXp("chat", ref, 5)) } }.awaitAll()
        }
        assertEquals(5, results.sum())
        assertEquals(5L, db.gamificationDao().sumXp())
        assertEquals(2, db.outboxDao().countPending())
        assertEquals(2, db.profileDao().get()!!.rowVersion)
        assertEquals(1, scheduled)
    }

    @Test fun dailyCapsResetAtVietnamMidnightButChatDoesNot() = runBlocking {
        val review = uid()
        val retake = uid()
        val chat = uid()
        clock.now = Instant.parse("2026-11-15T16:59:59Z")
        assertEquals(2, awarded(repo.addXp("review", review, 2)))
        assertEquals(2, awarded(repo.addXp("retake", retake, 2)))
        assertEquals(5, awarded(repo.addXp("chat", chat, 5)))
        assertEquals(0, awarded(repo.addXp("review", review, 2)))
        assertEquals(0, awarded(repo.addXp("retake", retake, 2)))
        assertTrue(repo.hasXpToday("review", review))
        clock.now = Instant.parse("2026-11-15T17:00:00Z")
        assertFalse(repo.hasXpToday("review", review))
        assertFalse(repo.hasXpToday("chat", chat))
        assertEquals(2, awarded(repo.addXp("review", review, 2)))
        assertEquals(2, awarded(repo.addXp("retake", retake, 2)))
        assertEquals(0, awarded(repo.addXp("chat", chat, 5)))
        assertEquals(2, db.profileDao().get()!!.currentStreak)
    }

    @Test fun quizAndPracticeRetriesStayDeduplicatedAcrossDays() = runBlocking {
        for (type in listOf("quiz", "practice")) {
            val ref = uid()
            assertEquals(20, awarded(repo.addXp(type, ref, 20)))
            clock.now = clock.now.plusSeconds(86400)
            assertEquals(0, awarded(repo.addXp(type, ref, 20)))
        }
    }

    @Test fun streakCountsDistinctDaysAndExpiresAfterMissedDay() = runBlocking {
        for (day in listOf(0L, 0L, 1L, 2L)) {
            clock.now = Instant.parse("2026-11-10T05:00:00Z").plusSeconds(day * 86400)
            awarded(repo.addXp("chat", uid(), 5))
        }
        assertEquals(3, db.profileDao().get()!!.currentStreak)
        clock.now = Instant.parse("2026-11-13T05:00:00Z")
        assertEquals(3, repo.observeXpStatus().first()!!.currentStreak)
        clock.now = Instant.parse("2026-11-14T05:00:00Z")
        assertEquals(0, repo.observeXpStatus().first()!!.currentStreak)
        awarded(repo.addXp("chat", uid(), 5))
        assertEquals(1, db.profileDao().get()!!.currentStreak)
        assertEquals(3, db.profileDao().get()!!.longestStreak)
    }

    @Test fun claimIsIdempotentAndRequeuesRewardWithLatestVersion() = runBlocking {
        awarded(repo.addXp("quiz", uid(), 100))
        val first = repo.claimReward(1) as AppResult.Success
        val second = repo.claimReward(1) as AppResult.Success
        assertEquals(first.data, second.data)
        val reward = db.gamificationDao().findUserReward(1)!!
        assertEquals("claimed", reward.status)
        assertEquals(2, reward.rowVersion)
        assertEquals(clock.millis(), reward.claimedAt)
        assertEquals(2, db.outboxDao().find("user_reward", reward.uid)!!.queuedVersion)
        assertEquals(2, scheduled) // grant + first claim
        assertEquals(AppConstants.ErrorCode.FORBIDDEN, (repo.claimReward(3) as AppResult.Error).code)
        assertEquals(AppConstants.ErrorCode.NO_DATA, (repo.claimReward(999) as AppResult.Error).code)
    }

    @Test fun invalidAndZeroXpHaveNoSideEffects() = runBlocking {
        assertTrue(repo.addXp("unknown", uid(), 5) is AppResult.Error)
        assertTrue(repo.addXp("chat", "not-uuid", 5) is AppResult.Error)
        assertTrue(repo.addXp("chat", uid(), -1) is AppResult.Error)
        assertEquals(0, awarded(repo.addXp("practice", uid(), 0)))
        assertEquals(0L, db.gamificationDao().sumXp())
        assertEquals(1, db.profileDao().get()!!.rowVersion)
        assertEquals(0, db.outboxDao().countPending())
        assertEquals(0, scheduled)
    }

    @Test fun missingProfileReturnsNoData() = runBlocking {
        db.clearAllTables()
        assertEquals(AppConstants.ErrorCode.NO_DATA, (repo.addXp("chat", uid(), 5) as AppResult.Error).code)
        assertNull(repo.observeXpStatus().first())
        assertEquals(0L, db.gamificationDao().sumXp())
    }

    @Test fun outboxFailureRollsBackLedgerAndProfile() = runBlocking {
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_xp_outbox BEFORE INSERT ON outbox WHEN NEW.entity = 'xp' " +
                "BEGIN SELECT RAISE(ABORT, 'forced test failure'); END"
        )
        assertTrue(repo.addXp("quiz", uid(), 300) is AppResult.Error)
        assertEquals(0L, db.gamificationDao().sumXp())
        assertEquals(0L, db.profileDao().get()!!.totalXp)
        assertEquals(1, db.profileDao().get()!!.rowVersion)
        assertTrue(repo.observeUserRewards().first().isEmpty())
        assertEquals(0, db.outboxDao().countPending())
        assertEquals(0, scheduled)
    }

    @Test fun claimOutboxFailureRollsBackClaim() = runBlocking {
        awarded(repo.addXp("quiz", uid(), 100))
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_reward_outbox BEFORE UPDATE ON outbox WHEN NEW.entity = 'user_reward' " +
                "BEGIN SELECT RAISE(ABORT, 'forced test failure'); END"
        )
        assertTrue(repo.claimReward(1) is AppResult.Error)
        val reward = db.gamificationDao().findUserReward(1)!!
        assertEquals("unclaimed", reward.status)
        assertNull(reward.claimedAt)
        assertEquals(1, reward.rowVersion)
        assertEquals(1, scheduled)
    }

    @Test fun schedulerFailureDoesNotUndoCommittedXp() = runBlocking {
        failSchedule = true
        assertEquals(5, awarded(repo.addXp("chat", uid(), 5)))
        assertEquals(5L, db.gamificationDao().sumXp())
        assertEquals(2, db.outboxDao().countPending())
    }

    @Test fun roomConfigControlsLevelsAndInvalidConfigFallsBack() = runBlocking {
        db.configDao().upsertAll(listOf(AppSettingEntity(
            settingKey = AppConstants.ConfigKey.XP_LEVEL_THRESHOLDS,
            settingValue = "[10,30]", updatedAt = clock.millis()
        )))
        awarded(repo.addXp("quiz", uid(), 30))
        assertEquals(3, db.profileDao().get()!!.level)
        assertEquals(60L, repo.observeXpStatus().first()!!.nextLevelMinXp)
        db.configDao().upsertAll(listOf(AppSettingEntity(
            settingKey = AppConstants.ConfigKey.XP_LEVEL_THRESHOLDS,
            settingValue = "[100,50]", updatedAt = clock.millis()
        )))
        assertEquals(1, repo.observeXpStatus().first()!!.level)
    }

    @Test fun uuidCaseDoesNotBypassDeduplication() = runBlocking {
        val ref = uid()
        assertEquals(5, awarded(repo.addXp("chat", ref.uppercase(), 5)))
        assertEquals(0, awarded(repo.addXp("chat", ref, 5)))
        assertTrue(repo.hasXpToday("chat", ref.uppercase()))
    }

    @Test fun observerReceivesCommittedXp() = runBlocking {
        withTimeout(5000) {
            val started = CompletableDeferred<Unit>()
            val observer = async {
                repo.observeXpStatus().onEach {
                    if (it?.totalXp == 0L) started.complete(Unit)
                }.first { it?.totalXp == 5L }
            }
            started.await()
            awarded(repo.addXp("chat", uid(), 5))
            assertEquals(5L, observer.await()!!.totalXp)
        }
    }

    private fun uid() = UUID.randomUUID().toString()
    private fun awarded(result: AppResult<Int>): Int = (result as AppResult.Success).data

    private class MutableClock : Clock() {
        var now: Instant = Instant.EPOCH
        override fun instant(): Instant = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = Clock.fixed(now, zone)
    }
}
