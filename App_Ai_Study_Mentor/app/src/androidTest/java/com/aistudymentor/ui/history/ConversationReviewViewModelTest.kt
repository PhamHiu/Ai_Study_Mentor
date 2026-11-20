package com.aistudymentor.ui.history

import android.view.LayoutInflater
import androidx.appcompat.view.ContextThemeWrapper
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.R
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.data.repository.*
import com.aistudymentor.databinding.FragmentConversationReviewBinding
import com.aistudymentor.usecase.history.*
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.RewardTheme
import com.aistudymentor.ui.theme.styleRes
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Room trong bộ nhớ + Main Android thật. Không dùng DB demo hoặc mạng. */
class ConversationReviewViewModelTest {
    private lateinit var db: AppDatabase
    private lateinit var xp: GamificationRepositoryImpl
    private lateinit var history: HistoryRepositoryImpl
    private var conversationId = 0L
    private lateinit var uid: String
    private val models = mutableListOf<ConversationReviewViewModel>()
    private val collectors = mutableListOf<Job>()

    @Before fun setup(): Unit = runBlocking {
        val now = System.currentTimeMillis()
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        xp = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(), db.configDao(),
            db.outboxDao(), Clock.systemUTC()) {}
        history = HistoryRepositoryImpl(db, db.conversationDao(), db.outboxDao()) {}
        db.profileDao().insert(ProfileEntity(userUid = UUID.randomUUID().toString(),
            email = "review-ui@example.com", updatedAt = now))
        uid = UUID.randomUUID().toString()
        conversationId = db.conversationDao().insertConversation(
            ConversationEntity(uid = uid, title = "Ôn tập", createdAt = now, updatedAt = now))
        db.conversationDao().insertMessage(
            MessageEntity(conversationLocalId = conversationId, sender = "ai", content = "Lời giải", createdAt = now))
    }

    @After fun cleanup(): Unit = runBlocking {
        collectors.forEach { it.cancelAndJoin() }
        withContext(Dispatchers.Main) { models.forEach { it.viewModelScope.cancel() } }
        db.close()
    }

    @Test fun reopeningAlreadyRewardedConversationShowsContinueWithoutPromisingTwoXp(): Unit = runBlocking {
        xp.addXp("review", uid, 2)
        val vm = model()
        val action = awaitAction(vm) { it.awardedToday == true }
        assertNull(action.earnedXp)
        assertLabel(action, R.string.history_review_continue)
        assertEquals(2L, db.gamificationDao().sumXp())
    }

    @Test fun successfulAwardAndRepeatImmediatelyUpdateButtonWithoutDuplicateXp(): Unit = runBlocking {
        val vm = model()
        assertLabel(awaitAction(vm) { it.awardedToday == false }, R.string.history_review_complete)
        withContext(Dispatchers.Main) { vm.review(); vm.review() }
        assertLabel(awaitAction(vm) { !it.busy && it.awardedToday == true && it.earnedXp == 2 },
            R.string.history_review_continue)
        withContext(Dispatchers.Main) { vm.review() }
        assertLabel(awaitAction(vm) { !it.busy && it.awardedToday == true && it.earnedXp == 0 },
            R.string.history_review_continue)
        assertEquals(2L, db.gamificationDao().sumXp())
    }

    @Test fun ledgerReadFailureShowsNeutralLabelAndRetryRestoresAvailableState(): Unit = runBlocking {
        var fail = true
        val repo = object : IGamificationRepository by xp {
            override suspend fun hasXpToday(sourceType: String, sourceRefUid: String): Boolean {
                if (fail) error("ledger unavailable")
                return xp.hasXpToday(sourceType, sourceRefUid)
            }
        }
        val vm = model(repo)
        withContext(Dispatchers.Main) { yield() }
        assertLabel(vm.reviewAction.value, R.string.history_review_complete_neutral)
        fail = false
        withContext(Dispatchers.Main) { vm.retry() }
        assertLabel(awaitAction(vm) { it.awardedToday == false }, R.string.history_review_complete)
        assertEquals(0L, db.gamificationDao().sumXp())
    }

    @Test fun failedAwardCanRetryAndOnlyCommittedXpChangesLabel(): Unit = runBlocking {
        var fail = true
        val repo = object : IGamificationRepository by xp {
            override suspend fun addXp(sourceType: String, sourceRefUid: String, xpAmount: Int): AppResult<Int> =
                if (fail) AppResult.Error("UNKNOWN", "Không lưu được") else xp.addXp(sourceType, sourceRefUid, xpAmount)
        }
        val vm = model(repo)
        awaitAction(vm) { it.awardedToday == false }
        withContext(Dispatchers.Main) { vm.review() }
        withTimeout(5000) { vm.message.first() }
        assertLabel(awaitAction(vm) { !it.busy && it.awardedToday == false }, R.string.history_review_complete)
        assertEquals(0L, db.gamificationDao().sumXp())
        fail = false
        withContext(Dispatchers.Main) { vm.review() }
        assertLabel(awaitAction(vm) { !it.busy && it.awardedToday == true }, R.string.history_review_continue)
        assertEquals(2L, db.gamificationDao().sumXp())
    }

    @Test fun savedXpFromPreviousVisitCannotOverrideTodaysLedgerOrBusyState(): Unit = runBlocking {
        val vm = model(savedXp = 2)
        val action = awaitAction(vm) { it.awardedToday == false }
        assertNull(action.earnedXp)
        assertLabel(action, R.string.history_review_complete)
        assertLabel(action.copy(busy = true), R.string.history_review_saving, enabled = false)
        assertLabel(ConversationReviewAction(awardedToday = false, earnedXp = 2),
            R.string.history_review_complete) // qua ngày: XP lần trước không được đổi nhãn hôm nay
    }

    private suspend fun model(repo: IGamificationRepository = xp, savedXp: Int? = null): ConversationReviewViewModel {
        val vm = withContext(Dispatchers.Main) {
            ConversationReviewViewModel(
                SavedStateHandle(mapOf(AppConstants.NavArgs.CONVERSATION_LOCAL_ID to conversationId, "review_xp" to savedXp)),
                ObserveHistoryConversationUseCase(history), ObserveHistoryMessagesUseCase(history),
                ToggleBookmarkUseCase(history), ReviewConversationUseCase(history, repo),
                ObserveConversationReviewStatusUseCase(history, repo),
                ReadHistoryAttachmentUseCase(object : IHistoryAttachmentRepository {
                    override suspend fun read(messageUid: String, pageIndex: Int, maxEdge: Int, thumbnail: Boolean) =
                        error("Không đọc tệp trong test này")
                }))
        }
        models += vm
        collectors += CoroutineScope(Dispatchers.Main).launch { vm.reviewAction.collect() }
        return vm
    }

    private suspend fun awaitAction(vm: ConversationReviewViewModel, predicate: (ConversationReviewAction) -> Boolean) =
        withTimeout(5000) { vm.reviewAction.first(predicate) }

    private suspend fun assertLabel(action: ConversationReviewAction, label: Int, enabled: Boolean = true) =
        withContext(Dispatchers.Main) {
            val context = ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().targetContext,
                RewardTheme.DEFAULT.styleRes)
            val binding = FragmentConversationReviewBinding.inflate(LayoutInflater.from(context))
            binding.renderReviewAction(action)
            assertEquals(context.getString(label), binding.btnReview.text.toString())
            assertEquals(enabled, binding.btnReview.isEnabled)
            if (label != R.string.history_review_complete) assertFalse(binding.btnReview.text.contains("+2 XP"))
        }
}
