package com.aistudymentor.ui.game

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.data.repository.*
import com.aistudymentor.usecase.game.*
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Hết giờ khi đang xác nhận: chỉ nộp/chuyển kết quả một lần, không phát lại xác nhận cũ. */
class QuizPlayViewModelTest {
    private lateinit var db: AppDatabase
    private lateinit var game: GameRepositoryImpl
    private lateinit var xp: GamificationRepositoryImpl
    private lateinit var attempt: QuizAttemptEntity
    private var quizId = 0L
    private val models = mutableListOf<QuizPlayViewModel>()
    private val collectors = mutableListOf<Job>()

    @Before fun setup(): Unit = runBlocking {
        val now = System.currentTimeMillis()
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        game = GameRepositoryImpl(db, db.gameDao(), db.attemptDao(), db.conversationDao(), db.outboxDao()) {}
        xp = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(), db.configDao(),
            db.outboxDao(), Clock.systemUTC()) {}
        db.profileDao().insert(ProfileEntity(userUid = UUID.randomUUID().toString(),
            email = "exam-ui@example.com", updatedAt = now))
        val gameId = db.gameDao().insertGame(GameEntity(gameMode = "EXAM", topic = "Exam UI", createdAt = now))
        quizId = db.gameDao().insertQuiz(QuizEntity(gameLocalId = gameId, totalPoints = 20.0,
            timeLimitMinutes = 1, difficultyQuizzes = "EASY", xpReward = 50, createdAt = now))
        val questions = db.gameDao().insertQuestions((1..2).map { index ->
            QuestionEntity(quizLocalId = quizId, questionText = "1 + 1", questionType = "MULTIPLE_CHOICE",
                optionA = "2", optionB = "3", correctAnswer = "A", difficultyQuestions = "EASY",
                points = 10.0, position = index)
        })
        attempt = game.startAttempt(quizId)
        game.saveAnswer(QuizAnswerEntity(attemptLocalId = attempt.localId, questionLocalId = questions.first(),
            selectedAnswer = "A", isCorrect = true, pointsEarned = 10.0))
    }

    @After fun cleanup(): Unit = runBlocking {
        collectors.forEach { it.cancelAndJoin() }
        withContext(Dispatchers.Main) { models.forEach { it.viewModelScope.cancel() } }
        db.close()
    }

    @Test fun timerExpiresAfterConfirmationAndOnlyOneResultAndXpAreProduced(): Unit = runBlocking {
        // Giữ luật timer thật; fixture còn khoảng 5 giây thay vì đợi 1 phút.
        db.attemptDao().updateAttempt(attempt.copy(startedAt = System.currentTimeMillis() - 55_000))
        val vm = model()
        val events = observeEvents(vm)
        awaitUi(vm) { (it.remainingSeconds ?: 0) > 0 }
        withContext(Dispatchers.Main) { vm.requestSubmit() }
        assertTrue(withTimeout(5000) { events.receive() } is QuizPlayEvent.ConfirmSubmit)
        val result = withTimeout(12000) {
            var event: QuizPlayEvent
            do { event = events.receive() } while (event !is QuizPlayEvent.ShowResult)
            event
        }
        assertEquals(attempt.localId, (result as QuizPlayEvent.ShowResult).attemptLocalId)
        withContext(Dispatchers.Main) { vm.requestSubmit(); vm.submit(); vm.submit(timeUp = true); yield() }
        assertTrue(events.tryReceive().isFailure)
        assertEquals("DONE", game.getAttempt(attempt.localId)!!.status)
        assertEquals(50, game.getAttempt(attempt.localId)!!.xpEarned)
        assertEquals(50L, db.gamificationDao().sumXp())
    }

    @Test fun submitInFlightIgnoresAdditionalConfirmationAndTimeoutRequests(): Unit = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        var calls = 0
        val repo = object : IGameRepository by game {
            override suspend fun submitAttempt(attemptLocalId: Long, score: Double, isXpRewarded: Boolean,
                xpEarned: Int?, completedAt: Long): AppResult<QuizAttemptEntity> {
                calls++
                entered.complete(Unit)
                gate.await()
                return game.submitAttempt(attemptLocalId, score, isXpRewarded, xpEarned, completedAt)
            }
        }
        val vm = model(repo)
        val events = observeEvents(vm)
        try {
            awaitUi(vm) { it.remainingSeconds != null }
            withContext(Dispatchers.Main) { vm.submit() }
            withTimeout(5000) { entered.await() }
            awaitUi(vm) { it.submitting }
            withContext(Dispatchers.Main) { vm.requestSubmit(); vm.submit(timeUp = true) }
            assertTrue(events.tryReceive().isFailure)
            gate.complete(Unit)
            assertTrue(withTimeout(5000) { events.receive() } is QuizPlayEvent.ShowResult)
            assertEquals(1, calls)
            assertEquals(50L, db.gamificationDao().sumXp())
        } finally { gate.complete(Unit) }
    }

    @Test fun submitFailureAllowsNewConfirmationAndSuccessfulRetry(): Unit = runBlocking {
        var fail = true
        val repo = object : IGameRepository by game {
            override suspend fun submitAttempt(attemptLocalId: Long, score: Double, isXpRewarded: Boolean,
                xpEarned: Int?, completedAt: Long): AppResult<QuizAttemptEntity> =
                if (fail) AppResult.Error("UNKNOWN", "Không lưu được bài")
                else game.submitAttempt(attemptLocalId, score, isXpRewarded, xpEarned, completedAt)
        }
        val vm = model(repo)
        val events = observeEvents(vm)
        awaitUi(vm) { it.remainingSeconds != null }
        withContext(Dispatchers.Main) { vm.submit() }
        assertTrue(withTimeout(5000) { events.receive() } is QuizPlayEvent.Message)
        awaitUi(vm) { !it.submitting }
        withContext(Dispatchers.Main) { vm.requestSubmit() }
        assertTrue(withTimeout(5000) { events.receive() } is QuizPlayEvent.ConfirmSubmit)
        fail = false
        withContext(Dispatchers.Main) { vm.submit() }
        assertTrue(withTimeout(5000) { events.receive() } is QuizPlayEvent.ShowResult)
        assertEquals(50L, db.gamificationDao().sumXp())
    }

    private suspend fun model(repo: IGameRepository = game) = withContext(Dispatchers.Main) {
        QuizPlayViewModel(SavedStateHandle(mapOf(AppConstants.NavArgs.QUIZ_ID to quizId)),
            GetQuizUseCase(repo), StartQuizUseCase(repo), AnswerQuestionUseCase(repo),
            SubmitQuizUseCase(repo, xp), ToggleNeedRememberUseCase(repo)).also { models += it }
    }
    private fun observeEvents(vm: QuizPlayViewModel): Channel<QuizPlayEvent> {
        val events = Channel<QuizPlayEvent>(Channel.UNLIMITED)
        collectors += CoroutineScope(Dispatchers.Main).launch {
            vm.events.collect { if (it !is QuizPlayEvent.Message || !it.text.contains("Tiếp tục")) events.send(it) }
        }
        return events
    }
    private suspend fun awaitUi(vm: QuizPlayViewModel, predicate: (QuizPlayUi) -> Boolean) =
        withTimeout(5000) { vm.uiState.first { it is UiState.Success && predicate(it.data) } }
}
