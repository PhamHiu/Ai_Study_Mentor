package com.aistudymentor.usecase.history

import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.remote.dto.config.LevelRewardDto
import com.aistudymentor.data.remote.dto.gamification.LeaderboardDto
import com.aistudymentor.data.remote.dto.gamification.XpStatusDto
import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.data.remote.dto.history.SubjectCountDto
import com.aistudymentor.data.remote.dto.record.UserRewardDto
import com.aistudymentor.data.repository.IHistoryRepository
import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.utils.AppResult
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HistoryUseCasesTest {
    private val history = FakeHistory()
    private val xp = FakeXp()
    private val review = ReviewConversationUseCase(history, xp)

    @Test fun searchNormalizesInputWithoutGrantingXp() = runBlocking {
        SearchHistoryUseCase(history)("  Newton  ", " PHYSICS ")
        assertEquals("Newton", history.query)
        assertEquals("PHYSICS", history.subject)
        SearchHistoryUseCase(history)("", " ")
        assertNull(history.subject)
        assertEquals(0, xp.calls)
    }

    @Test fun missingOrInvalidConversationCannotReceiveXp() = runBlocking {
        assertEquals("VALIDATION_ERROR", (review(0) as AppResult.Error).code)
        history.conversation = null
        assertEquals("NO_DATA", (review(1) as AppResult.Error).code)
        assertEquals(0, xp.calls)
    }

    @Test fun unansweredOrBlankAnswerCannotReceiveXp() = runBlocking {
        history.messages = listOf(MessageEntity(conversationLocalId = 1, sender = "user", content = "?", createdAt = 0))
        assertTrue(review(1) is AppResult.Error)
        history.messages = listOf(MessageEntity(conversationLocalId = 1, sender = "ai", content = " ", createdAt = 0))
        assertTrue(review(1) is AppResult.Error)
        assertEquals(0, xp.calls)
    }

    @Test fun reviewUsesStableUidAndActualGrantedAmount() = runBlocking {
        val uid = history.conversation!!.uid
        xp.amount = 2
        assertEquals(2, (review(1) as AppResult.Success).data)
        assertEquals(Triple("review", uid, 2), xp.last)
        xp.amount = 0
        assertEquals(0, (review(1) as AppResult.Success).data)
        assertEquals(2, xp.calls)
    }

    @Test fun missingProfileErrorFromXpIsPreserved() = runBlocking {
        xp.failure = AppResult.Error("NO_DATA", "Chưa có hồ sơ")
        assertEquals(xp.failure, review(1))
    }

    @Test fun roomReadFailureReturnsErrorWithoutGrantingXp() = runBlocking {
        history.readFailure = IOException("database unavailable")
        assertEquals("UNKNOWN", (review(1) as AppResult.Error).code)
        assertEquals(0, xp.calls)
    }

    @Test fun cancellationIsNotConvertedToUserError() = runBlocking {
        history.readFailure = CancellationException("cancelled")
        try { review(1); fail("Cancellation must propagate") }
        catch (_: CancellationException) { assertEquals(0, xp.calls) }
    }

    @Test fun blankBookmarkUidIsRejectedBeforeRepository() = runBlocking {
        assertTrue(ToggleBookmarkUseCase(history)(" ") is AppResult.Error)
        assertNull(history.toggled)
    }


    private val activeProfile = XpStatusDto(10, 1, 0, 100, 1, 1)
    private fun prepareBookmarks() {
        history.bookmarks = flowOf(listOf(
            MessageEntity(conversationLocalId = 1, sender = "ai", content = "A", bookmark = true, createdAt = 0),
            MessageEntity(conversationLocalId = 1, sender = "ai", content = "B", bookmark = true, createdAt = 0)))
        xp.status = flowOf(activeProfile)
    }
    private fun status(days: Flow<LocalDate> = flowOf(LocalDate.of(2026, 11, 16))) =
        ObserveBookmarkReviewStatusUseCase(history, xp) { days }

    @Test fun bookmarkStatusReadsStableConversationUidOnceWithoutGrantingXp(): Unit = runBlocking {
        prepareBookmarks()
        assertEquals(mapOf(1L to false), status()().first())
        assertEquals(listOf("review" to history.conversation!!.uid), xp.checkedRefs)
        assertEquals(0, xp.calls)
    }

    @Test fun bookmarkStatusShowsReviewedOnlyWhenLedgerSaysToday(): Unit = runBlocking {
        prepareBookmarks()
        xp.reviewed = true
        assertEquals(mapOf(1L to true), status()().first())
        assertEquals(0, xp.calls)
    }

    @Test fun bookmarkStatusWithoutProfileDoesNotAdvertiseXp(): Unit = runBlocking {
        prepareBookmarks()
        xp.status = flowOf(null)
        assertTrue(status()().first().isEmpty())
        assertTrue(xp.checkedRefs.isEmpty())
    }

    @Test fun emptyBookmarksDoNotQueryOrGrantXp(): Unit = runBlocking {
        xp.status = flowOf(activeProfile)
        assertTrue(status()().first().isEmpty())
        assertTrue(xp.checkedRefs.isEmpty())
        assertEquals(0, xp.calls)
    }

    @Test fun bookmarkStatusRefreshesAtMidnightEvenWhenXpStatusIsUnchanged(): Unit = runBlocking {
        prepareBookmarks()
        xp.reviewed = true
        val days = MutableStateFlow(LocalDate.of(2026, 11, 16))
        withTimeout(3000) {
            val ready = CompletableDeferred<Unit>()
            val next = async {
                status(days)().onEach { if (it[1L] == true) ready.complete(Unit) }
                    .first { it[1L] == false }
            }
            ready.await()
            xp.reviewed = false
            days.value = days.value.plusDays(1)
            assertEquals(mapOf(1L to false), next.await())
        }
        assertEquals(0, xp.calls)
    }

    @Test fun bookmarkStatusUpdatesAfterReviewOnTheSameSubscription(): Unit = runBlocking {
        prepareBookmarks()
        val state = MutableStateFlow<XpStatusDto?>(activeProfile)
        xp.status = state
        withTimeout(3000) {
            val ready = CompletableDeferred<Unit>()
            val next = async {
                status()().onEach { if (it[1L] == false) ready.complete(Unit) }
                    .first { it[1L] == true }
            }
            ready.await()
            xp.reviewed = true
            state.value = activeProfile.copy(totalXp = 12)
            assertEquals(mapOf(1L to true), next.await())
        }
        assertEquals(0, xp.calls)
    }

    @Test fun bookmarkReadErrorIsNotConvertedIntoUnreviewedStatus(): Unit = runBlocking {
        prepareBookmarks()
        xp.checkFailure = IOException("ledger unavailable")
        try { status()().first(); fail("Không được giả trạng thái còn XP khi đọc lỗi") }
        catch (_: IOException) { assertEquals(0, xp.calls) }
    }

    @Test fun bookmarkStatusCancellationPropagates(): Unit = runBlocking {
        prepareBookmarks()
        xp.checkFailure = CancellationException("cancelled")
        try { status()().first(); fail("Cancellation must propagate") }
        catch (_: CancellationException) { assertEquals(0, xp.calls) }
    }

    private fun conversationStatus(days: Flow<LocalDate> = flowOf(LocalDate.of(2026, 11, 18))) =
        ObserveConversationReviewStatusUseCase(history, xp) { days }

    @Test fun reviewScreenReadsTodayByStableUidEvenWithoutBookmarks(): Unit = runBlocking {
        xp.status = flowOf(activeProfile)
        xp.reviewed = true
        assertEquals(true, conversationStatus()(1).first())
        assertEquals(listOf("review" to history.conversation!!.uid), xp.checkedRefs)
        assertEquals(0, xp.calls)
    }

    @Test fun reviewScreenWithoutProfileOrConversationDoesNotPromiseXp(): Unit = runBlocking {
        assertNull(conversationStatus()(1).first())
        xp.status = flowOf(activeProfile)
        history.conversation = null
        assertNull(conversationStatus()(1).first())
        assertNull(conversationStatus()(0).first())
        assertTrue(xp.checkedRefs.isEmpty())
        assertEquals(0, xp.calls)
    }

    @Test fun reviewScreenCanAdvertiseXpOnlyAfterSuccessfulLedgerRead(): Unit = runBlocking {
        xp.status = flowOf(activeProfile)
        assertEquals(false, conversationStatus()(1).first())
        assertEquals(0, xp.calls)
    }

    @Test fun reviewScreenUpdatesOnAwardWithoutReopening(): Unit = runBlocking {
        val profile = MutableStateFlow<XpStatusDto?>(activeProfile)
        xp.status = profile
        withTimeout(3000) {
            val ready = CompletableDeferred<Unit>()
            val changed = async {
                conversationStatus()(1).onEach { if (it == false) ready.complete(Unit) }.first { it == true }
            }
            ready.await()
            xp.reviewed = true
            profile.value = activeProfile.copy(totalXp = 12)
            assertEquals(true, changed.await())
        }
        assertEquals(0, xp.calls)
    }

    @Test fun reviewScreenResetsAtVietnamMidnightWithUnchangedTotalXp(): Unit = runBlocking {
        xp.status = flowOf(activeProfile)
        xp.reviewed = true
        val days = MutableStateFlow(LocalDate.of(2026, 11, 18))
        withTimeout(3000) {
            val ready = CompletableDeferred<Unit>()
            val changed = async {
                conversationStatus(days)(1).onEach { if (it == true) ready.complete(Unit) }.first { it == false }
            }
            ready.await()
            xp.reviewed = false
            days.value = days.value.plusDays(1)
            assertEquals(false, changed.await())
        }
        assertEquals(0, xp.calls)
    }

    @Test fun reviewScreenLedgerFailureDoesNotBecomeAvailableXp(): Unit = runBlocking {
        xp.status = flowOf(activeProfile)
        xp.checkFailure = IOException("ledger unavailable")
        try { conversationStatus()(1).first(); fail("Không được hứa XP khi đọc ledger lỗi") }
        catch (_: IOException) { assertEquals(0, xp.calls) }
    }

    @Test fun reviewScreenStatusCancellationPropagates(): Unit = runBlocking {
        xp.status = flowOf(activeProfile)
        xp.checkFailure = CancellationException("cancelled")
        try { conversationStatus()(1).first(); fail("Cancellation must propagate") }
        catch (_: CancellationException) { assertEquals(0, xp.calls) }
    }

    private class FakeHistory : IHistoryRepository {
        var bookmarks: Flow<List<MessageEntity>> = flowOf(emptyList())
        var query = ""
        var subject: String? = null
        var toggled: String? = null
        var readFailure: Exception? = null
        var conversation: HistoryItemDto? = HistoryItemDto(1, UUID.randomUUID().toString(), "Toán", "MATH",
            "Tóm tắt", 1, "2026-11-16T00:00:00Z", "2026-11-16T00:00:00Z")
        var messages = listOf(MessageEntity(conversationLocalId = 1, sender = "ai", content = "Lời giải", createdAt = 0))
        override fun searchHistory(query: String, subject: String?): Flow<List<HistoryItemDto>> {
            this.query = query; this.subject = subject
            return flowOf(listOfNotNull(conversation))
        }
        override fun observeConversation(conversationLocalId: Long): Flow<HistoryItemDto?> = flow {
            readFailure?.let { throw it }; emit(conversation)
        }
        override fun observeMessages(conversationLocalId: Long) = flowOf(messages)
        override fun observeBookmarks() = bookmarks
        override suspend fun toggleBookmark(messageUid: String): AppResult<Boolean> {
            toggled = messageUid; return AppResult.Success(true)
        }
        override fun observeSubjectCounts() = flowOf(emptyList<SubjectCountDto>())
        override fun observeFrequentTopics(limit: Int) = flowOf(listOfNotNull(conversation))
    }

    private class FakeXp : IGamificationRepository {
        var status: Flow<XpStatusDto?> = flowOf(null)
        var reviewed = false
        var checkFailure: Exception? = null
        val checkedRefs = mutableListOf<Pair<String, String>>()
        var calls = 0
        var last: Triple<String, String, Int>? = null
        var amount = 2
        var failure: AppResult.Error? = null
        override suspend fun addXp(sourceType: String, sourceRefUid: String, xpAmount: Int): AppResult<Int> {
            calls++; last = Triple(sourceType, sourceRefUid, xpAmount)
            return failure ?: AppResult.Success(amount)
        }
        override suspend fun settleAttemptXp(attemptLocalId: Long, sourceType: String, xpAmount: Int): AppResult<Int> =
            error("History không chốt XP bài làm")
        override suspend fun hasXpToday(sourceType: String, sourceRefUid: String): Boolean {
            checkFailure?.let { throw it }
            checkedRefs += sourceType to sourceRefUid
            return reviewed
        }
        override fun observeXpStatus() = status
        override fun observeRewards() = flowOf(emptyList<LevelRewardDto>())
        override fun observeUserRewards() = flowOf(emptyList<UserRewardDto>())
        override suspend fun claimReward(rewardId: Long): AppResult<UserRewardDto> = AppResult.Error("NO_DATA", "")
        override suspend fun getLeaderboard(): AppResult<LeaderboardDto> = AppResult.Error("NO_DATA", "")
    }
}
