package com.aistudymentor.data.repository

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.data.remote.dto.game.AiQuestionDto
import com.aistudymentor.data.remote.dto.progress.InsightDto
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import com.aistudymentor.ui.chat.PracticePlayViewModel
import com.aistudymentor.ui.chat.PracticeSession
import com.aistudymentor.usecase.chat.ObserveMessagesUseCase
import com.aistudymentor.usecase.game.*
import com.aistudymentor.utils.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

/** Practice của B → UseCase C → Room/XP D; không cần mạng hay DB demo. */
class PracticeRoomIntegrationTest {
    private lateinit var db: AppDatabase
    private lateinit var game: GameRepositoryImpl
    private lateinit var xp: GamificationRepositoryImpl
    private lateinit var chat: ChatRepositoryImpl
    private lateinit var questions: List<QuestionEntity>
    private var quizId = 0L
    private val now = Instant.parse("2026-11-16T05:00:00Z").toEpochMilli()
    private val models = mutableListOf<PracticePlayViewModel>()

    @Before fun setUp(): Unit = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        game = GameRepositoryImpl(db, db.gameDao(), db.attemptDao(), db.conversationDao(), db.outboxDao()) {}
        val clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)
        xp = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(), db.configDao(), db.outboxDao(), clock) {}
        chat = ChatRepositoryImpl(ctx, db, db.conversationDao(), db.gamificationDao(), db.profileDao(),
            db.gameDao(), db.outboxDao(), clock) {}
        db.profileDao().insert(ProfileEntity(userUid = UUID.randomUUID().toString(), email = "practice-test@example.com", updatedAt = now))
        val conv = db.conversationDao().insertConversation(ConversationEntity(title = "Phép cộng",
            subject = "MATH", createdAt = now, updatedAt = now))
        quizId = (chat.savePracticeFromChat(conv, "Phép cộng", "EASY", listOf(
            AiQuestionDto("1 + 1 = ?", "MULTIPLE_CHOICE", listOf("2", "3", "4", "5"), "A", difficulty = "EASY"),
            AiQuestionDto("2 + 2 = ?", "SHORT_ANSWER", correctAnswer = "4", difficulty = "EASY")
        )) as AppResult.Success).data
        questions = game.getQuestions(quizId)
    }

    @After fun tearDown(): Unit = runBlocking {
        withContext(Dispatchers.Main) { models.forEach { it.viewModelScope.cancel() } }
        db.close()
    }

    @Test fun answerResumeSubmitAndRetryKeepRoomScoreAndActualXp() = runBlocking {
        val first = start()
        assertTrue(AnswerQuestionUseCase(game)(first.localId, questions[0], "A") is AppResult.Success)
        val resumed = (StartQuizUseCase(game)(quizId) as AppResult.Success).data
        assertEquals(first.localId, resumed.attempt.localId)
        assertTrue(resumed.resumed)
        assertEquals("A", resumed.answers.single().selectedAnswer)
        assertTrue(AnswerQuestionUseCase(game)(first.localId, questions[1], "sai") is AppResult.Success)
        val result = (SubmitQuizUseCase(game, xp)(first.localId, now) as AppResult.Success).data
        assertEquals(5, result.xpEarned)
        assertFalse(result.xpPending)
        assertEquals(10.0, result.score, 0.001)
        assertEquals(5, db.attemptDao().getAttempt(first.localId)!!.xpEarned)
        val repeated = (SubmitQuizUseCase(game, xp)(first.localId, now + 86400000) as AppResult.Success).data
        assertEquals(5, repeated.xpEarned)
        assertEquals(5L, db.gamificationDao().sumXp())
        val stats = ProgressRepositoryImpl(db, progressFiles(db)).observeSummary().first()
        assertEquals(1L, stats.completedAttempts)
        assertEquals(2L, stats.totalAnswers)
        assertEquals(1L, stats.correctAnswers)
        assertTrue(AnswerQuestionUseCase(game)(first.localId, questions[1], "4") is AppResult.Error)
        assertEquals("sai", db.attemptDao().getAnswers(first.localId).last().selectedAnswer)
    }

    @Test fun retakesUseDailyCapAndDoNotInflateFirstAttemptAccuracy() = runBlocking {
        val first = start()
        answerAll(first.localId, bothCorrect = false)
        assertEquals(5, submit(first.localId, now).xpEarned)
        val second = start()
        answerAll(second.localId, bothCorrect = true)
        db.attemptDao().updateAttempt(second.copy(startedAt = now + 60000))
        assertEquals(2, submit(second.localId, now + 120000).xpEarned)
        val third = start()
        answerAll(third.localId, bothCorrect = true)
        db.attemptDao().updateAttempt(third.copy(startedAt = now + 180000))
        assertEquals(0, submit(third.localId, now + 300000).xpEarned)
        assertEquals(7L, db.gamificationDao().sumXp())
        assertTrue(db.gamificationDao().hasXp("practice", first.uid))
        assertTrue(db.gamificationDao().hasXp("retake", game.getQuiz(quizId)!!.uid))
        val stats = ProgressRepositoryImpl(db, progressFiles(db)).observeSummary().first()
        assertEquals(3L, stats.completedAttempts)
        assertEquals(2L, stats.totalAnswers)
        assertEquals(1L, stats.correctAnswers)
        assertEquals(180000L, stats.reviewTimeMillis)
    }

    @Test fun failedXpLeavesDoneAttemptAndRetrySettlesWithoutLosingScore() = runBlocking {
        val first = start()
        answerAll(first.localId, bothCorrect = false)
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_practice_xp BEFORE INSERT ON outbox WHEN NEW.entity = 'xp' " +
                "BEGIN SELECT RAISE(ABORT, 'test pending XP'); END")
        val pending = submit(first.localId, now)
        assertTrue(pending.xpPending)
        assertEquals(0, pending.xpEarned)
        assertNull(game.getAttempt(first.localId)!!.xpEarned)
        assertEquals("DONE", game.getAttempt(first.localId)!!.status)
        assertEquals(2, game.getAnswers(first.localId).size)
        assertEquals(1L, ProgressRepositoryImpl(db, progressFiles(db)).observeSummary().first().completedAttempts)
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_practice_xp")
        assertEquals(5, submit(first.localId, now + 60000).xpEarned)
        assertEquals(5, submit(first.localId, now + 60000).xpEarned)
        assertEquals(5L, db.gamificationDao().sumXp())
    }

    @Test fun concurrentStartsShareOneUnfinishedAttempt() = runBlocking {
        val starts = coroutineScope {
            List(4) { async(Dispatchers.IO) { StartQuizUseCase(game)(quizId) } }.awaitAll()
        }
        val ids = starts.map { (it as AppResult.Success).data.attempt.localId }.toSet()
        assertEquals(1, ids.size)
        assertEquals(0L, db.gamificationDao().sumXp())
    }

    // Nộp trắng không phải lượt đầu (F33): lượt làm thật sau đó vẫn nhận đủ XP lượt đầu và còn suất +2 làm lại.
    @Test fun blankSubmitDoesNotBlockFirstAttemptXp() = runBlocking {
        val blank = start()
        assertEquals(0, submit(blank.localId, now).xpEarned)
        assertFalse(game.getAttempt(blank.localId)!!.isXpRewarded)
        val real = start()
        answerAll(real.localId, bothCorrect = true)
        assertEquals(10, submit(real.localId, now + 60000).xpEarned)
        assertTrue(game.getAttempt(real.localId)!!.isXpRewarded)
        val retake = start()
        answerAll(retake.localId, bothCorrect = true)
        assertEquals(2, submit(retake.localId, now + 120000).xpEarned)
        assertEquals(12L, db.gamificationDao().sumXp())
    }

    @Test fun practiceViewModelRestoresSavedAnswerAndDoneResultAfterRecreation() = runBlocking {
        val saved = SavedStateHandle(mapOf("quizLocalId" to quizId))
        val first = model(saved)
        val opened = await(first) { !it.busy }
        withContext(Dispatchers.Main) { first.answer("A") }
        await(first) { !it.busy && it.answers.size == 1 }
        withContext(Dispatchers.Main) { first.viewModelScope.cancel() }
        val second = model(SavedStateHandle(mapOf("quizLocalId" to quizId,
            "practice_attempt_id" to opened.attempt.localId)))
        val restored = await(second) { !it.busy && it.answers.size == 1 }
        assertEquals(opened.attempt.localId, restored.attempt.localId)
        assertEquals("A", restored.answers[questions[0].localId]!!.selectedAnswer)
        withContext(Dispatchers.Main) { second.submit() }
        val done = await(second) { !it.busy && it.done && !it.xpPending }
        assertEquals(5, done.attempt.xpEarned)
        withContext(Dispatchers.Main) { second.viewModelScope.cancel() }
        val third = model(SavedStateHandle(mapOf("quizLocalId" to quizId,
            "practice_attempt_id" to opened.attempt.localId)))
        val restoredDone = await(third) { !it.busy && it.done }
        assertEquals(opened.attempt.localId, restoredDone.attempt.localId)
        assertEquals(5L, db.gamificationDao().sumXp())
        withContext(Dispatchers.Main) { third.restart() }
        val retake = await(third) { !it.busy && !it.done }
        assertNotEquals(opened.attempt.localId, retake.attempt.localId)
        assertTrue(retake.answers.isEmpty())
    }

    @Test fun practiceViewModelShowsPendingXpAndRetriesSameAttempt() = runBlocking {
        val vm = model(SavedStateHandle(mapOf("quizLocalId" to quizId)))
        await(vm) { !it.busy }
        withContext(Dispatchers.Main) { vm.answer("A") }
        val answered = await(vm) { !it.busy && it.answers.isNotEmpty() }
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_vm_xp BEFORE INSERT ON outbox WHEN NEW.entity = 'xp' " +
                "BEGIN SELECT RAISE(ABORT, 'test pending VM'); END")
        withContext(Dispatchers.Main) { vm.submit() }
        val pending = await(vm) { !it.busy && it.done && it.xpPending }
        assertEquals(answered.attempt.localId, pending.attempt.localId)
        assertNull(pending.attempt.xpEarned)
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_vm_xp")
        withContext(Dispatchers.Main) { vm.retryXp(); vm.retryXp() }
        val settled = await(vm) { !it.busy && it.done && !it.xpPending }
        assertEquals(5, settled.attempt.xpEarned)
        assertEquals(answered.attempt.localId, settled.attempt.localId)
        assertEquals(5L, db.gamificationDao().sumXp())
    }

    private suspend fun start(): QuizAttemptEntity = (StartQuizUseCase(game)(quizId) as AppResult.Success).data.attempt
    private suspend fun submit(id: Long, at: Long) = (SubmitQuizUseCase(game, xp)(id, at) as AppResult.Success).data
    private suspend fun answerAll(id: Long, bothCorrect: Boolean) {
        assertTrue(AnswerQuestionUseCase(game)(id, questions[0], "A") is AppResult.Success)
        assertTrue(AnswerQuestionUseCase(game)(id, questions[1], if (bothCorrect) "4" else "sai") is AppResult.Success)
    }

    private suspend fun model(saved: SavedStateHandle): PracticePlayViewModel = withContext(Dispatchers.Main) {
        PracticePlayViewModel(saved, GetQuizUseCase(game), StartQuizUseCase(game), AnswerQuestionUseCase(game),
            SubmitQuizUseCase(game, xp), ObserveAttemptUseCase(game), ToggleNeedRememberUseCase(game),
            ObserveMessagesUseCase(chat, UnusedAi, NetworkMonitor(InstrumentationRegistry.getInstrumentation().targetContext))
        ).also { models.add(it) }
    }

    private suspend fun await(vm: PracticePlayViewModel, matches: (PracticeSession) -> Boolean): PracticeSession =
        withTimeout(5000) {
            vm.uiState.filterIsInstance<UiState.Success<PracticeSession>>().map { it.data }.first(matches)
        }

    private object UnusedAi : IAiRepository {
        private fun unused(): Nothing = error("Test Room/ViewModel không được gọi AI")
        override suspend fun ask(question: String, attachmentPath: String?, conversationSummary: String?, styleOverride: String?, onDelta: (suspend (String) -> Unit)?, onRestart: (suspend () -> Unit)?, answerPolicyNote: String?, useContentModel: Boolean): AppResult<AiAnswerDto> = unused()
        override suspend fun suggestTitle(transcript: String): AppResult<String> = unused()
        override suspend fun suggestPracticeFocus(transcript: String): AppResult<List<String>> = unused()
        override suspend fun recognizeText(imagePath: String, ocr: com.aistudymentor.utils.TranslateLanguage.Ocr): String = unused()
        override suspend fun translateText(text: String, from: com.aistudymentor.utils.TranslateLanguage, to: com.aistudymentor.utils.TranslateLanguage): AppResult<TranslationOutput> = unused()
        override suspend fun translateImage(imagePath: String, from: com.aistudymentor.utils.TranslateLanguage, to: com.aistudymentor.utils.TranslateLanguage): AppResult<TranslationOutput> = unused()
        override suspend fun extractText(attachmentPath: String): AppResult<String> = unused()
        override suspend fun improve(originalAnswer: String, instruction: String): AppResult<String> = unused()
        override suspend fun generateQuestions(feature: String, topic: String, questionType: String, difficulty: String, count: Int, context: String?): AppResult<List<AiQuestionDto>> = unused()
        override suspend fun generateQuestions(topic: String, questionTypes: List<String>, difficulty: String, count: Int, contextSummary: String?, isPractice: Boolean): AppResult<List<AiQuestionDto>> = unused()
        override suspend fun insight(statsSummary: String): AppResult<InsightDto> = unused()
        override suspend fun getChatQuotaStatus(): Pair<Int, Int> = unused()
    }
}
