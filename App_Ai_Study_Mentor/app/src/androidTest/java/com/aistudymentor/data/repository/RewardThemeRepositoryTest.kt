package com.aistudymentor.data.repository

import android.os.Looper
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.utils.*
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Room riêng và preference giả; không đọc/sửa DB demo, không khởi tạo Auth/AI/WorkManager. */
class RewardThemeRepositoryTest {
    private lateinit var db: AppDatabase
    private val preferences = ConcurrentHashMap<String, String>()
    private val writes = AtomicInteger()
    private val uid = UUID.randomUUID().toString()
    private lateinit var original: ProfileEntity
    @Volatile private var failWrite = false
    @Volatile private var cancelWrite = false

    @Before fun setUp(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
        original = profile(uid)
        db.profileDao().insert(original)
        catalogAndClaims()
    }
    @After fun tearDown() { db.close() }

    @Test fun defaultResetWithoutAChoiceDoesNotWrite(): Unit = runBlocking {
        assertTrue(repository().equipTheme(null) is AppResult.Success)
        assertTrue(preferences.isEmpty())
        assertEquals(0, writes.get())
    }

    @Test fun usesClaimedThemePersistsAcrossRepositoryRecreationWithoutChangingRoom(): Unit = runBlocking {
        val rewards = db.gamificationDao().getUserRewards()
        val repo = repository()
        assertEquals(RewardTheme.DEFAULT, repo.observeTheme().first())
        assertTrue(repo.equipTheme(2) is AppResult.Success)
        assertEquals(RewardTheme.OCEAN, repo.observeTheme().first())
        assertEquals(RewardTheme.OCEAN, repository().observeTheme().first())
        assertEquals(original, db.profileDao().get())
        assertEquals(rewards, db.gamificationDao().getUserRewards())
        assertEquals(0, db.outboxDao().countPending())
        assertEquals(0L, db.gamificationDao().sumXp())
        assertNull(db.configDao().get("theme"))
        assertEquals(1, writes.get())
    }

    @Test fun invalidUnknownWrongTypeLockedAndUnclaimedRewardsDoNotWrite(): Unit = runBlocking {
        val repo = repository()
        for (id in listOf(0L, -1L, 1L, 3L, 4L, 6L, 999L)) {
            assertTrue("id=$id", repo.equipTheme(id) is AppResult.Error)
        }
        assertTrue(preferences.isEmpty())
        assertEquals(0, writes.get())
        assertEquals(RewardTheme.DEFAULT, repo.observeTheme().first())
    }

    @Test fun concurrentUseAndResetAreIdempotent(): Unit = runBlocking {
        val repo = repository()
        coroutineScope {
            List(12) { async(Dispatchers.Default) { assertTrue(repo.equipTheme(2) is AppResult.Success) } }.awaitAll()
        }
        assertEquals(1, writes.get())
        assertTrue(repo.equipTheme(5) is AppResult.Success)
        assertEquals(RewardTheme.GALAXY, repo.observeTheme().first())
        repeat(2) { assertTrue(repo.equipTheme(null) is AppResult.Success) }
        assertEquals(RewardTheme.DEFAULT, repository().observeTheme().first())
        assertEquals(3, writes.get())
    }

    @Test fun sameSubscriptionUpdatesWhenPreferenceChanges(): Unit = runBlocking {
        val repo = repository()
        val events = Channel<RewardTheme>(Channel.UNLIMITED)
        val job = launch { repo.observeTheme().collect { events.send(it) } }
        try {
            assertEquals(RewardTheme.DEFAULT, withTimeout(5000) { events.receive() })
            repo.equipTheme(2)
            assertEquals(RewardTheme.OCEAN, withTimeout(5000) { events.receive() })
            repo.equipTheme(5)
            assertEquals(RewardTheme.GALAXY, withTimeout(5000) { events.receive() })
            repo.equipTheme(null)
            assertEquals(RewardTheme.DEFAULT, withTimeout(5000) { events.receive() })
        } finally { job.cancelAndJoin() }
    }

    @Test fun failedWriteKeepsPreviousThemeAndCanRetry(): Unit = runBlocking {
        val repo = repository()
        repo.equipTheme(2)
        failWrite = true
        assertTrue(repo.equipTheme(5) is AppResult.Error)
        assertEquals(RewardTheme.OCEAN, repo.observeTheme().first())
        failWrite = false
        assertTrue(repo.equipTheme(5) is AppResult.Success)
        assertEquals(RewardTheme.GALAXY, repo.observeTheme().first())
    }

    @Test fun cancellationIsPreservedAndDoesNotChangeChoice(): Unit = runBlocking {
        val repo = repository()
        repo.equipTheme(2)
        cancelWrite = true
        try { repo.equipTheme(5); fail("Cancellation must propagate") }
        catch (_: CancellationException) { }
        assertEquals(RewardTheme.OCEAN, repo.observeTheme().first())
    }

    @Test fun missingProfileAndAccountSwitchNeverReuseAnotherUsersTheme(): Unit = runBlocking {
        val repo = repository()
        repo.equipTheme(2)
        db.clearAllTables()
        assertEquals(RewardTheme.DEFAULT, repo.observeTheme().first())
        assertEquals(AppConstants.ErrorCode.NO_DATA, (repo.equipTheme(2) as AppResult.Error).code)
        val otherUid = UUID.randomUUID().toString()
        db.profileDao().insert(profile(otherUid))
        catalogAndClaims()
        assertEquals(RewardTheme.DEFAULT, repo.observeTheme().first())
        repo.equipTheme(5)
        db.clearAllTables()
        db.profileDao().insert(profile(uid))
        catalogAndClaims()
        assertEquals(RewardTheme.OCEAN, repository().observeTheme().first())
        assertEquals(2, preferences.size)
    }

    @Test fun catalogOrOwnershipChangesRevalidateSelectionOnTheSameFlow(): Unit = runBlocking {
        val repo = repository()
        repo.equipTheme(2)
        val ready = CompletableDeferred<Unit>()
        val next = async {
            repo.observeTheme().onEach { if (it == RewardTheme.OCEAN) ready.complete(Unit) }
                .first { it == RewardTheme.DEFAULT }
        }
        withTimeout(5000) {
            ready.await()
            val owned = db.gamificationDao().findUserReward(2)!!
            db.gamificationDao().updateUserReward(owned.copy(status = "unclaimed"))
            assertEquals(RewardTheme.DEFAULT, next.await())
        }
        assertTrue(repo.equipTheme(2) is AppResult.Error)
        val owned = db.gamificationDao().findUserReward(2)!!
        db.gamificationDao().updateUserReward(owned.copy(status = "claimed"))
        db.gamificationDao().upsertLevelRewards(listOf(LevelRewardEntity(2, 3, "Đổi loại", null, "avatar", "avatar_owl")))
        assertEquals(RewardTheme.DEFAULT, repo.observeTheme().first())
        assertEquals(original, db.profileDao().get())
        assertEquals(1, writes.get())
    }

    @Test fun corruptOrUnsupportedPreferenceFallsBackWithoutOverwritingIt(): Unit = runBlocking {
        for (value in listOf("bad", "-1:theme_ocean", "2:theme_unknown", "5:theme_ocean")) {
            preferences["reward_theme.v1.$uid"] = value
            assertEquals(RewardTheme.DEFAULT, repository().observeTheme().first())
            assertEquals(value, preferences["reward_theme.v1.$uid"])
        }
        assertEquals(0, writes.get())
    }

    private fun repository() = RewardThemeRepositoryImpl(db, { key ->
        assertNotSame(Looper.getMainLooper(), Looper.myLooper())
        preferences[key]
    }, { key, value ->
        assertNotSame(Looper.getMainLooper(), Looper.myLooper())
        if (cancelWrite) throw CancellationException("test cancellation")
        if (failWrite) false else {
            preferences[key] = value
            writes.incrementAndGet()
            true
        }
    })

    private fun profile(userUid: String) = ProfileEntity(userUid = userUid,
        email = "theme-test@example.com", displayName = "Giữ hồ sơ", subjects = listOf("MATH"),
        totalXp = 300, level = 3, currentStreak = 2, updatedAt = 1, rowVersion = 7)

    private suspend fun catalogAndClaims() {
        db.gamificationDao().upsertLevelRewards(listOf(
            LevelRewardEntity(1, 2, "Avatar", null, "avatar", "avatar_owl"),
            LevelRewardEntity(2, 3, "Đại dương", null, "theme", "theme_ocean"),
            LevelRewardEntity(3, 4, "Chưa nhận", null, "theme", "theme_galaxy"),
            LevelRewardEntity(4, 5, "Chưa hỗ trợ", null, "theme", "server_theme"),
            LevelRewardEntity(5, 6, "Thiên hà", null, "theme", "theme_galaxy"),
            LevelRewardEntity(6, 7, "Còn khóa", null, "theme", "theme_ocean")))
        for (id in 1L..5L) db.gamificationDao().insertUserReward(UserLevelRewardEntity(
            rewardId = id, status = if (id == 3L) "unclaimed" else "claimed", unlockedAt = 1, claimedAt = 2))
    }
}
