package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.local.entity.XpLedgerEntity
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import com.aistudymentor.usecase.gamification.ObserveChatXpUseCase
import com.aistudymentor.usecase.home.GetHomeSummaryUseCase
import com.aistudymentor.utils.AppResult
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Room riêng; kiểm cả nguồn ghi B và các điểm đọc D, không gọi provider hay DB demo. */
class ChatXpReadIntegrationTest {
    private lateinit var db: AppDatabase
    private lateinit var xp: GamificationRepositoryImpl
    private val now = Instant.parse("2026-11-18T05:00:00Z").toEpochMilli()
    private val clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        db.profileDao().insert(ProfileEntity(userUid = UUID.randomUUID().toString(),
            email = "chat-xp@example.test", updatedAt = now))
        xp = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(), db.configDao(),
            db.outboxDao(), clock) {}
    }

    @After fun close() { db.close() }

    @Test fun badgeMatchesAiUidAndChatSourceAcrossDaysWithoutWriting() = runBlocking {
        val conversation = conversation()
        val ai = message(conversation, uid = UUID.randomUUID().toString().uppercase())
        val user = message(conversation, sender = "user")
        val zero = message(conversation)
        val other = message(conversation())
        entry("chat", ai.uid.lowercase(), 7, now - 10 * 86_400_000L)
        entry("review", ai.uid, 20)
        entry("quiz", ai.uid, 30)
        entry("chat", user.uid, 9)
        entry("chat", zero.uid, 0)
        entry("chat", zero.uid, -1)
        entry("chat", other.uid, 11)
        val profile = db.profileDao().get()
        val total = db.gamificationDao().sumXp()
        assertEquals(mapOf(ai.uid.lowercase() to 7L), ObserveChatXpUseCase(xp)(conversation).first())
        assertEquals(profile, db.profileDao().get())
        assertEquals(total, db.gamificationDao().sumXp())
        assertEquals(0, db.outboxDao().countPending())
        db.openHelper.writableDatabase.execSQL("DELETE FROM users")
        assertTrue(xp.observeMessageXp(conversation).first().isEmpty())
    }

    @Test fun roomSubscriptionUpdatesAfterRealXpAndClearsWhenDataIsRemoved() = runBlocking {
        val conversation = conversation()
        val ai = message(conversation)
        val events = Channel<Map<String, Long>>(Channel.UNLIMITED)
        val collector = launch { ObserveChatXpUseCase(xp)(conversation).collect { events.send(it) } }
        try {
            assertTrue(withTimeout(5000) { events.receive() }.isEmpty())
            assertEquals(5, (xp.addXp("chat", ai.uid, 5) as AppResult.Success).data)
            assertEquals(mapOf(ai.uid to 5L), withTimeout(5000) { events.receive() })
            assertEquals(0, (xp.addXp("chat", ai.uid, 5) as AppResult.Success).data)
            assertEquals(mapOf(ai.uid to 5L), xp.observeMessageXp(conversation).first())
            db.clearAllTables()
            assertTrue(withTimeout(5000) { events.receive() }.isEmpty())
        } finally {
            collector.cancelAndJoin()
            events.close()
        }
    }

    @Test fun committedChatXpMatchesHomeAndProgressWhileRollbackAndImproveDoNotFakeRewards() = runBlocking {
        val conversation = conversation()
        val question = message(conversation, sender = "user", content = "1 + 1 bằng bao nhiêu?")
        val chat = ChatRepositoryImpl(InstrumentationRegistry.getInstrumentation().targetContext,
            db, db.conversationDao(), db.gamificationDao(), db.profileDao(), db.gameDao(),
            db.outboxDao(), clock) {}
        val answer = AiAnswerDto(answer = "1 + 1 = 2", subject = "MATH", suggestedTitle = "Phép cộng")
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_badge_xp BEFORE INSERT ON outbox WHEN NEW.entity = 'xp' " +
                "BEGIN SELECT RAISE(ABORT, 'test rollback'); END")
        assertTrue(chat.saveAiAnswerAndRewardXp(question.localId, answer) is AppResult.Error)
        assertTrue(xp.observeMessageXp(conversation).first().isEmpty())
        assertEquals(0L, db.gamificationDao().sumXp())
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_badge_xp")
        val ai = (chat.saveAiAnswerAndRewardXp(question.localId, answer) as AppResult.Success).data
        val badge = xp.observeMessageXp(conversation).first()
        assertEquals(mapOf(ai.uid to 5L), badge)
        val history = HistoryRepositoryImpl(db, db.conversationDao(), db.outboxDao()) {}
        val home = GetHomeSummaryUseCase(xp, history)().first()!!
        assertEquals(5L, home.xp.totalXp)
        assertEquals(5L, home.xp.weeklyXp)
        assertEquals(5L, ProgressRepositoryImpl(db, progressFiles(db)).observeSummary(null, null).first().totalXp)
        chat.saveAiAnswerAndRewardXp(question.localId, answer)
        assertTrue(chat.saveImprovedAnswer(ai.localId, "Giải thích thêm", true) is AppResult.Success)
        assertEquals(badge, xp.observeMessageXp(conversation).first())
        assertEquals(5L, db.gamificationDao().sumXp())
    }

    private suspend fun conversation(): Long = db.conversationDao().insertConversation(
        ConversationEntity(title = "Kiểm tra XP", createdAt = now, updatedAt = now))

    private suspend fun message(conversation: Long, sender: String = "ai",
        uid: String = UUID.randomUUID().toString(), content: String = "Lời giải"): MessageEntity {
        val row = MessageEntity(uid = uid, conversationLocalId = conversation, sender = sender,
            content = content, requestState = if (sender == "user") "RECEIVED" else null, createdAt = now)
        return row.copy(localId = db.conversationDao().insertMessage(row))
    }

    private suspend fun entry(source: String, ref: String, amount: Int, time: Long = now) {
        db.gamificationDao().insertXp(XpLedgerEntity(
            sourceType = source, sourceRefUid = ref, xpAmount = amount, createdAt = time))
    }
}
