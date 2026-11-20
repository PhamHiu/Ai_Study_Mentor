package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.local.entity.XpLedgerEntity
import com.aistudymentor.fakedata.FakeAccount
import com.aistudymentor.fakedata.RewardVerificationSeeder
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.RewardTheme
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Kiểm tra fixture trong Room riêng; không đọc DB demo hoặc preference thật trên điện thoại. */
class RewardVerificationSeederTest {
    private lateinit var db: AppDatabase
    private val now = 1_800_000_000_000L
    private val packageId = RewardVerificationSeeder.APPLICATION_ID

    @Before fun setUp(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        profile(FakeAccount.USER_UID)
    }
    @After fun close() { db.close() }

    @Test fun disabledWrongPackageAndRealAccountNeverModifyData(): Unit = runBlocking {
        val initial = db.profileDao().get()
        assertFalse(seed(false, packageId))
        assertFalse(seed(true, "com.aistudymentor"))
        assertEquals(initial, db.profileDao().get())
        assertEquals(117L, db.gamificationDao().sumXp())
        db.clearAllTables()
        profile(UUID.randomUUID().toString())
        val other = db.profileDao().get()
        assertFalse(seed())
        assertEquals(other, db.profileDao().get())
        assertEquals(117L, db.gamificationDao().sumXp())
        assertNull(db.gamificationDao().findXpByUid(RewardVerificationSeeder.MARKER))
    }

    @Test fun fixtureProvidesLevelSixButProductionRepositoryMustUnlockAndClaim(): Unit = runBlocking {
        assertTrue(seed())
        assertEquals(0, db.outboxDao().countPending())
        assertTrue(db.gamificationDao().getUserRewards().isEmpty())
        val xp = repository()
        val status = xp.observeXpStatus().first()!!
        assertEquals(6, status.level)
        assertEquals(status.totalXp, db.profileDao().get()!!.totalXp)
        assertEquals(5, xp.observeRewards().first().size)
        assertTrue(db.gamificationDao().getUserRewards().all { it.status == "unclaimed" })
        assertNull(db.profileDao().get()!!.urlAvt)
        assertTrue(xp.equipAvatar(1) is AppResult.Error)
    }

    @Test fun reseedPreservesClaimedAvatarThemeXpAndOutbox(): Unit = runBlocking {
        assertTrue(seed())
        val xp = repository()
        xp.observeRewards().first()
        assertTrue(xp.claimReward(1) is AppResult.Success)
        assertTrue(xp.equipAvatar(1) is AppResult.Success)
        assertTrue(xp.claimReward(2) is AppResult.Success)
        val preferences = mutableMapOf<String, String>()
        val theme = RewardThemeRepositoryImpl(db, preferences::get) { key, value ->
            preferences[key] = value; true
        }
        assertTrue(theme.equipTheme(2) is AppResult.Success)
        val owner = db.profileDao().get()
        val rewards = db.gamificationDao().getUserRewards()
        val outbox = db.outboxDao().countPending()
        val total = db.gamificationDao().sumXp()
        repeat(3) { assertFalse(seed()) }
        assertEquals(owner, db.profileDao().get())
        assertEquals(rewards, db.gamificationDao().getUserRewards())
        assertEquals(outbox, db.outboxDao().countPending())
        assertEquals(total, db.gamificationDao().sumXp())
        assertEquals(RewardTheme.OCEAN, theme.observeTheme().first())
    }

    private suspend fun seed(enabled: Boolean = true, applicationId: String = packageId) =
        RewardVerificationSeeder(db).seedIfMissing(enabled, applicationId, now)

    private fun repository() = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(),
        db.configDao(), db.outboxDao(), java.time.Clock.systemUTC()) {}

    private suspend fun profile(uid: String) {
        db.profileDao().insert(ProfileEntity(userUid = uid, email = "f35@example.test",
            totalXp = 117, level = 2, updatedAt = now))
        db.gamificationDao().insertXp(XpLedgerEntity(sourceType = "quiz",
            sourceRefUid = UUID.randomUUID().toString(), xpAmount = 117, createdAt = now))
    }
}
