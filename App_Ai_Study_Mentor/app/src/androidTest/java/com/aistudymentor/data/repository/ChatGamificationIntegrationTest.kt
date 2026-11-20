package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

/** Chạy DAO/transaction Chat và lõi XP thật, không gọi AI hay mở DB demo. */
class ChatGamificationIntegrationTest {
    private lateinit var db: AppDatabase
    private lateinit var chat: ChatRepositoryImpl
    private val now = Instant.parse("2026-11-16T05:00:00Z").toEpochMilli()
    private var scheduled = 0
    private val answer = AiAnswerDto(answer = "1 + 1 = 2", subject = "MATH", suggestedTitle = "Phép cộng")

    @Before fun setUp(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        chat = repository { scheduled++ }
        db.profileDao().insert(ProfileEntity(userUid = UUID.randomUUID().toString(), email = "chat-test@example.com", updatedAt = now))
        db.configDao().upsertAll(listOf(AppSettingEntity(AppConstants.ConfigKey.XP_LEVEL_THRESHOLDS, "[5,20]", now)))
        db.gamificationDao().upsertLevelRewards(listOf(
            LevelRewardEntity(1, 2, "Cú mèo", null, "avatar", "avatar_owl")))
    }

    @After fun tearDown() { db.close() }

    @Test fun chatUsesConfiguredLevelUpdatesStreakUnlocksRewardAndQueuesOutbox() = runBlocking {
        val user = question()
        val ai = (chat.saveAiAnswerAndRewardXp(user.localId, answer) as AppResult.Success).data
        val profile = db.profileDao().get()!!
        assertEquals(5L, profile.totalXp)
        assertEquals(2, profile.level) // cấu hình [5,20], không dùng mốc mặc định 100
        assertEquals(1, profile.currentStreak)
        assertEquals("unclaimed", db.gamificationDao().findUserReward(1)!!.status)
        assertEquals("COMPLETED", db.conversationDao().getMessage(user.localId)!!.requestState)
        assertTrue(db.gamificationDao().hasXp("chat", ai.uid))
        assertEquals(5, db.outboxDao().countPending())
        assertEquals(1, scheduled)
    }

    @Test fun retriesAndConcurrentSavesReturnOneAiMessageAndOneXpEntry() = runBlocking {
        val user = question()
        val results = coroutineScope {
            List(5) { async(Dispatchers.IO) { chat.saveAiAnswerAndRewardXp(user.localId, answer) } }.awaitAll()
        }
        assertTrue(results.all { it is AppResult.Success })
        val ids = results.map { (it as AppResult.Success).data.uid }.toSet()
        assertEquals(1, ids.size)
        assertEquals(2, db.conversationDao().observeMessages(user.conversationLocalId).first().size)
        assertEquals(5L, db.gamificationDao().sumXp())
        assertEquals(2, db.profileDao().get()!!.rowVersion)
        val again = repository {}.saveAiAnswerAndRewardXp(user.localId, answer.copy(answer = "Nội dung thử lại"))
        assertEquals(ids.single(), (again as AppResult.Success).data.uid)
        assertEquals(5L, db.gamificationDao().sumXp())
    }

    @Test fun xpOutboxFailureRollsBackAnswerSummaryProfileAndCanRetry() = runBlocking {
        val user = question()
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_chat_xp BEFORE INSERT ON outbox WHEN NEW.entity = 'xp' " +
                "BEGIN SELECT RAISE(ABORT, 'test rollback'); END")
        assertTrue(chat.saveAiAnswerAndRewardXp(user.localId, answer) is AppResult.Error)
        assertEquals("RECEIVED", db.conversationDao().getMessage(user.localId)!!.requestState)
        assertEquals(1, db.conversationDao().observeMessages(user.conversationLocalId).first().size)
        assertNull(db.conversationDao().getSummary(user.conversationLocalId))
        assertEquals(0L, db.gamificationDao().sumXp())
        assertEquals(0L, db.profileDao().get()!!.totalXp)
        assertNull(db.gamificationDao().findUserReward(1))
        assertEquals(0, db.outboxDao().countPending())
        assertEquals(0, scheduled)
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_chat_xp")
        assertTrue(chat.saveAiAnswerAndRewardXp(user.localId, answer) is AppResult.Success)
        assertEquals(5L, db.gamificationDao().sumXp())
    }

    @Test fun missingProfileDoesNotLeaveAnAnsweredMessageWithoutXp() = runBlocking {
        db.clearAllTables()
        val user = question()
        assertTrue(chat.saveAiAnswerAndRewardXp(user.localId, answer) is AppResult.Error)
        assertEquals("RECEIVED", db.conversationDao().getMessage(user.localId)!!.requestState)
        assertEquals(1, db.conversationDao().observeMessages(user.conversationLocalId).first().size)
        assertEquals(0L, db.gamificationDao().sumXp())
    }

    @Test fun schedulerFailureAfterCommitKeepsSuccessfulAnswerAndXp() = runBlocking {
        val user = question()
        val failing = repository { throw IllegalStateException("WorkManager unavailable") }
        assertTrue(failing.saveAiAnswerAndRewardXp(user.localId, answer) is AppResult.Success)
        assertEquals(5L, db.gamificationDao().sumXp())
        assertEquals("COMPLETED", db.conversationDao().getMessage(user.localId)!!.requestState)
        assertTrue(db.outboxDao().countPending() > 0)
        assertTrue(failing.saveAiAnswerAndRewardXp(user.localId, answer) is AppResult.Success)
        assertEquals(5L, db.gamificationDao().sumXp())
    }

    @Test fun improveSavedAnswerDoesNotGrantAnotherReward() = runBlocking {
        val ai = (chat.saveAiAnswerAndRewardXp(question().localId, answer) as AppResult.Success).data
        assertTrue(chat.saveImprovedAnswer(ai.localId, "Giải thích thêm: kết quả là 2", true) is AppResult.Success)
        assertEquals(5L, db.gamificationDao().sumXp())
    }

    @Test fun failedSaveCanRetryWithoutLeavingQuestionProcessing() = runBlocking {
        val user = question()
        chat.updateRequestState(user.localId, "PROCESSING", false)
        val noAi = java.lang.reflect.Proxy.newProxyInstance(IAiRepository::class.java.classLoader,
            arrayOf(IAiRepository::class.java)) { _, _, _ -> error("Không gọi AI trong test lưu Room") } as IAiRepository
        val noAccount = java.lang.reflect.Proxy.newProxyInstance(IAccountRepository::class.java.classLoader,
            arrayOf(IAccountRepository::class.java)) { _, _, _ -> error("Không đọc hồ sơ trong test lưu Room") } as IAccountRepository
        val useCase = com.aistudymentor.usecase.chat.GetAiAnswerUseCase(chat, noAi,
            com.aistudymentor.utils.NetworkMonitor(InstrumentationRegistry.getInstrumentation().targetContext),
            noAccount,
            com.aistudymentor.usecase.chat.AiStreamBus(),
            com.aistudymentor.usecase.chat.ConversationMemoryManager(chat),
            com.aistudymentor.usecase.chat.understanding.QuestionTypeRouter(),
            com.aistudymentor.usecase.chat.understanding.AnswerStylePolicy(),
            com.aistudymentor.usecase.chat.AnswerPhotoResolver(com.aistudymentor.data.remote.integration.ai.WikimediaPhotoClient()))
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_retry_xp BEFORE INSERT ON outbox WHEN NEW.entity = 'xp' " +
                "BEGIN SELECT RAISE(ABORT, 'test retry'); END")
        assertTrue(useCase.saveAnswer(user.localId, answer) is AppResult.Error)
        assertEquals("FAILED", chat.getMessage(user.localId)!!.requestState)
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_retry_xp")
        assertTrue(useCase.saveAnswer(user.localId, answer) is AppResult.Success)
        assertEquals("COMPLETED", chat.getMessage(user.localId)!!.requestState)
        assertEquals(5L, db.gamificationDao().sumXp())
    }

    @Test fun lateStateUpdatesCannotReopenACommittedAnswer() = runBlocking {
        val user = question()
        assertTrue(chat.saveAiAnswerAndRewardXp(user.localId, answer) is AppResult.Success)
        chat.updateRequestState(user.localId, "FAILED", false)
        chat.updateRequestState(user.localId, "PROCESSING", false)
        assertEquals("COMPLETED", chat.getMessage(user.localId)!!.requestState)
        assertEquals(5L, db.gamificationDao().sumXp())
    }

    private fun repository(schedule: () -> Unit) = ChatRepositoryImpl(
        InstrumentationRegistry.getInstrumentation().targetContext, db, db.conversationDao(),
        db.gamificationDao(), db.profileDao(), db.gameDao(), db.outboxDao(),
        Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC), schedule)

    private suspend fun question(): MessageEntity {
        val conversation = db.conversationDao().insertConversation(
            ConversationEntity(title = "Câu hỏi mới", createdAt = now - 60000, updatedAt = now - 60000))
        val question = MessageEntity(conversationLocalId = conversation, sender = "user", content = "1 + 1 bằng bao nhiêu?",
            requestId = UUID.randomUUID().toString(), requestState = "RECEIVED", createdAt = now - 60000)
        return question.copy(localId = db.conversationDao().insertMessage(question))
    }
}
