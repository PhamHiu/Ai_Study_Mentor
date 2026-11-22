package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.LevelRewardEntity
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.local.entity.UserLevelRewardEntity
import com.aistudymentor.data.local.entity.XpLedgerEntity
import com.aistudymentor.utils.*
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** DB in-memory riêng; không đọc/xóa dữ liệu demo, không khởi tạo Auth hoặc AI. */
class RewardAvatarRepositoryTest {
    private lateinit var db: AppDatabase
    private val now = Instant.parse("2026-11-17T05:00:00Z").toEpochMilli()
    private val clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)
    private val scheduled = AtomicInteger()
    private lateinit var original: ProfileEntity

    @Before fun setUp(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
        original = ProfileEntity(userUid = UUID.randomUUID().toString(), email = "avatar-test@example.com",
            displayName = "Giữ hồ sơ", educationLevel = "THPT", subjects = listOf("MATH"),
            explanationStyle = "detailed", totalXp = 117, level = 2, currentStreak = 3,
            longestStreak = 5, updatedAt = now - 1000, rowVersion = 10)
        db.profileDao().insert(original)
        db.gamificationDao().insertXp(XpLedgerEntity(sourceType = "chat",
            sourceRefUid = UUID.randomUUID().toString(), xpAmount = 117, createdAt = now))
        db.gamificationDao().upsertLevelRewards(listOf(
            LevelRewardEntity(1, 2, "Cú mèo", null, "avatar", "avatar_owl"),
            LevelRewardEntity(2, 3, "Theme", null, "theme", "theme_ocean"),
            LevelRewardEntity(3, 4, "Huy hiệu", null, "badge", "badge_diligent"),
            LevelRewardEntity(4, 5, "Phi hành gia", null, "avatar", "avatar_astronaut"),
            LevelRewardEntity(5, 1, "Avatar chưa hỗ trợ", null, "avatar", "server_avatar"),
            LevelRewardEntity(6, 1, "Chưa nhận", null, "avatar", "avatar_owl")
        ))
        for (id in listOf(1L, 2L, 3L, 4L, 5L)) {
            db.gamificationDao().insertUserReward(UserLevelRewardEntity(rewardId = id,
                status = "claimed", unlockedAt = now - 2000, claimedAt = now - 1000))
        }
        db.gamificationDao().insertUserReward(UserLevelRewardEntity(rewardId = 6,
            status = "unclaimed", unlockedAt = now - 2000))
    }

    @After fun tearDown() { db.close() }

    @Test fun applyingClaimedAvatarOnlyPatchesAvatarAndQueuesProfile(): Unit = runBlocking {
        val owned = db.gamificationDao().getUserRewards()
        assertTrue(repository().equipAvatar(1) is AppResult.Success)
        assertEquals(original.copy(urlAvt = RewardAvatar.OWL.uri, updatedAt = now, rowVersion = 11),
            db.profileDao().get())
        assertEquals(owned, db.gamificationDao().getUserRewards())
        assertEquals(117L, db.gamificationDao().sumXp())
        assertEquals(11, db.outboxDao().find("profile", original.userUid)!!.queuedVersion)
        assertEquals(1, db.outboxDao().countPending())
        assertEquals(1, scheduled.get())
    }

    @Test fun lockedUnclaimedWrongTypeUnknownValueAndInvalidIdsCannotChangeAvatar(): Unit = runBlocking {
        val repo = repository()
        for (id in listOf(0L, -1L, 2L, 3L, 5L, 6L, 999L)) {
            assertTrue("id=$id", repo.equipAvatar(id) is AppResult.Error)
        }
        // Xóa quyền sở hữu một avatar có trong danh mục: không cho dùng dù UI bị gọi trực tiếp.
        db.gamificationDao().upsertLevelRewards(listOf(
            LevelRewardEntity(7, 1, "Còn khóa", null, "avatar", "avatar_astronaut")))
        assertEquals("FORBIDDEN", (repo.equipAvatar(7) as AppResult.Error).code)
        assertEquals(original, db.profileDao().get())
        assertEquals(0, db.outboxDao().countPending())
        assertEquals(0, scheduled.get())
    }

    @Test fun repeatedAndConcurrentApplyIsIdempotentAndDoesNotClaimAgain(): Unit = runBlocking {
        coroutineScope {
            List(12) { async(Dispatchers.Default) {
                assertTrue(repository().equipAvatar(1) is AppResult.Success)
            } }.awaitAll()
        }
        assertEquals(11, db.profileDao().get()!!.rowVersion)
        assertEquals(1, scheduled.get())
        assertEquals(1, db.gamificationDao().findUserReward(1)!!.rowVersion)
    }

    @Test fun choiceSurvivesRepositoryRecreationAndResetIsIdempotent(): Unit = runBlocking {
        repository().equipAvatar(4) // quyền CLAIMED đã có được giữ kể cả khi mốc cấp thay đổi
        assertEquals(RewardAvatar.ASTRONAUT.uri, db.profileDao().observe().first()!!.urlAvt)
        assertTrue(repository().equipAvatar(4) is AppResult.Success)
        assertEquals(11, db.profileDao().get()!!.rowVersion)
        assertTrue(repository().equipAvatar(null) is AppResult.Success)
        assertTrue(repository().equipAvatar(null) is AppResult.Success)
        assertEquals(original.copy(updatedAt = now, rowVersion = 11), db.profileDao().get())   // D2 (11 Mục 3.2): bản 11 chưa gửi ⇒ sửa tiếp giữ 11
        assertEquals(11, db.outboxDao().find("profile", original.userUid)!!.queuedVersion)
        assertEquals(2, scheduled.get())
    }

    @Test fun outboxFailureRollsBackAvatarAndCanRetry(): Unit = runBlocking {
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_avatar BEFORE INSERT ON outbox WHEN NEW.entity = 'profile' " +
                "BEGIN SELECT RAISE(ABORT, 'test profile failure'); END")
        assertTrue(repository().equipAvatar(1) is AppResult.Error)
        assertEquals(original, db.profileDao().get())
        assertEquals(0, db.outboxDao().countPending())
        assertEquals(0, scheduled.get())
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_avatar")
        assertTrue(repository().equipAvatar(1) is AppResult.Success)
        assertEquals(11, db.profileDao().get()!!.rowVersion)
    }

    @Test fun concurrentXpAndAvatarKeepEachOthersFields(): Unit = runBlocking {
        coroutineScope {
            val avatar = async(Dispatchers.Default) { repository().equipAvatar(1) }
            val xp = async(Dispatchers.Default) {
                repository().addXp("chat", UUID.randomUUID().toString(), 5)
            }
            assertTrue(avatar.await() is AppResult.Success)
            assertEquals(5, (xp.await() as AppResult.Success).data)
        }
        val profile = db.profileDao().get()!!
        assertEquals(RewardAvatar.OWL.uri, profile.urlAvt)
        assertEquals(122L, profile.totalXp)
        assertEquals(11, profile.rowVersion)   // D2 (11 Mục 3.2): XP + avatar cùng đợt chưa gửi ⇒ 1 version mới (10 ⇒ 11)
        assertEquals(original.displayName, profile.displayName)
        assertEquals(original.subjects, profile.subjects)
        assertEquals(original.explanationStyle, profile.explanationStyle)
        assertEquals(11, db.outboxDao().find("profile", original.userUid)!!.queuedVersion)
    }

    @Test fun schedulerFailureKeepsCommittedChoice(): Unit = runBlocking {
        assertTrue(repository { error("scheduler unavailable") }.equipAvatar(1) is AppResult.Success)
        assertEquals(RewardAvatar.OWL.uri, db.profileDao().get()!!.urlAvt)
        assertEquals(11, db.outboxDao().find("profile", original.userUid)!!.queuedVersion)
    }

    @Test fun missingProfileDoesNotWriteAndNewAccountDoesNotInheritAvatar(): Unit = runBlocking {
        repository().equipAvatar(1)
        db.clearAllTables()
        assertEquals("NO_DATA", (repository().equipAvatar(1) as AppResult.Error).code)
        db.profileDao().insert(original.copy(userUid = UUID.randomUUID().toString()))
        assertNull(db.profileDao().get()!!.urlAvt)
        assertEquals("NO_DATA", (repository().equipAvatar(1) as AppResult.Error).code)
        assertEquals(0, db.outboxDao().countPending())
    }

    private fun repository(schedule: () -> Unit = { scheduled.incrementAndGet(); Unit }) =
        GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(), db.configDao(),
            db.outboxDao(), clock, schedule)
}
