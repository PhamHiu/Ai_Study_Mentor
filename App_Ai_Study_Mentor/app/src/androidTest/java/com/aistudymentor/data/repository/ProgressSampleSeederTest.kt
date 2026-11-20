package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.fakedata.FakeAccount
import com.aistudymentor.fakedata.FakeDataSeeder
import com.aistudymentor.fakedata.ProgressSampleSeeder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.Instant

class ProgressSampleSeederTest {
    private lateinit var db: AppDatabase
    private val now = Instant.parse("2026-11-16T05:00:00Z").toEpochMilli()
    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
    }
    @After fun tearDown() { db.close() }

    @Test fun addsOnceToExistingDemoWithoutChangingProfileXpOrOutbox() = runBlocking {
        val profile = ProfileEntity(userUid = FakeAccount.USER_UID, email = FakeAccount.EMAIL,
            displayName = "Tên đã sửa", totalXp = 119, level = 2, updatedAt = now)
        db.profileDao().insert(profile)
        val seed = ProgressSampleSeeder(db)
        assertTrue(seed.seedIfMissing(now))
        val summary = ProgressRepositoryImpl(db, progressFiles(db)).observeSummary().first()
        assertEquals(10L, summary.totalQuestions)
        assertEquals(6L, summary.completedAttempts)
        assertEquals(12L, summary.totalAnswers)
        assertEquals(6L, summary.correctAnswers)
        assertEquals(18 * 60000L, summary.reviewTimeMillis)
        assertFalse(seed.seedIfMissing(now + 86400000))
        assertEquals(summary, ProgressRepositoryImpl(db, progressFiles(db)).observeSummary().first())
        assertEquals(profile, db.profileDao().get())
        assertEquals(0L, db.gamificationDao().sumXp())
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM outbox").use {
            assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
        }
    }

    @Test fun fixtureAnswersDoNotLeaveQuestionsWaitingForNetwork() = runBlocking {
        db.profileDao().insert(ProfileEntity(userUid = FakeAccount.USER_UID, email = FakeAccount.EMAIL, updatedAt = now))
        assertTrue(ProgressSampleSeeder(db).seedIfMissing(now))
        assertTrue(db.conversationDao().getPendingUserMessages().isEmpty())
        val users = db.conversationDao().observeConversations().first().flatMap {
            db.conversationDao().observeMessages(it.localId).first().filter { row -> row.sender == "user" }
        }
        assertEquals(10, users.size)
        assertTrue(users.all { it.requestState == AppConstants.RequestState.COMPLETED })
    }

    @Test fun repairsOnlyOldFixturePairsAndPreservesUserPendingMessageAndXp() = runBlocking {
        val profile = ProfileEntity(userUid = FakeAccount.USER_UID, email = FakeAccount.EMAIL,
            totalXp = 119, level = 2, updatedAt = now)
        db.profileDao().insert(profile)
        val seed = ProgressSampleSeeder(db)
        seed.seedIfMissing(now)
        val fixture = db.conversationDao().observeConversations().first().first { it.title == "Ôn tập mẫu tiến độ 3" }
        val user = db.conversationDao().observeMessages(fixture.localId).first().first { it.sender == "user" }
        db.conversationDao().updateMessageRequestState(user.localId, AppConstants.RequestState.RECEIVED)
        val realConversation = db.conversationDao().insertConversation(ConversationEntity(
            title = "Câu hỏi tự tạo", createdAt = now, updatedAt = now))
        val pending = MessageEntity(conversationLocalId = realConversation, sender = "user",
            content = "Câu hỏi ôn tập mẫu 1", requestState = AppConstants.RequestState.RECEIVED, createdAt = now)
        db.conversationDao().insertMessage(pending)
        val before = ProgressRepositoryImpl(db, progressFiles(db)).observeSummary().first()
        assertFalse(seed.seedIfMissing(now + 86400000))
        assertEquals(AppConstants.RequestState.COMPLETED, db.conversationDao().getMessage(user.localId)!!.requestState)
        assertEquals(listOf(pending.uid), db.conversationDao().getPendingUserMessages().map { it.uid })
        assertFalse(seed.seedIfMissing(now + 2 * 86400000))
        assertEquals(before, ProgressRepositoryImpl(db, progressFiles(db)).observeSummary().first())
        assertEquals(profile, db.profileDao().get())
        assertEquals(0L, db.gamificationDao().sumXp())
        assertEquals(0, db.outboxDao().countPending())
    }

    @Test fun skipsNonDemoAccount() = runBlocking {
        db.profileDao().insert(ProfileEntity(userUid = "real-user", email = "real@example.com", updatedAt = now))
        assertFalse(ProgressSampleSeeder(db).seedIfMissing(now))
        assertEquals(0L, ProgressRepositoryImpl(db, progressFiles(db)).observeSummary().first().completedAttempts)
    }

    @Test fun startupSeedsBaseAndProgressOnceAndPreservesClaimedRewardOnRerun() = runBlocking {
        val seed = FakeDataSeeder(db)
        assertTrue(seed.seedIfEmpty())
        val reward = db.gamificationDao().findUserReward(1)!!
        db.gamificationDao().updateUserReward(reward.copy(status = "claimed", claimedAt = now, rowVersion = 2))
        val before = ProgressRepositoryImpl(db, progressFiles(db)).observeSummary().first()
        val profile = db.profileDao().get()
        assertFalse(seed.seedIfEmpty())
        assertEquals(before, ProgressRepositoryImpl(db, progressFiles(db)).observeSummary().first())
        assertEquals(profile, db.profileDao().get())
        assertEquals("claimed", db.gamificationDao().findUserReward(1)!!.status)
        assertEquals(117L, db.gamificationDao().sumXp())
    }
}
