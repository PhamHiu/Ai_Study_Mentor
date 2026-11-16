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

    private class FakeHistory : IHistoryRepository {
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
        override fun observeBookmarks() = flowOf(emptyList<MessageEntity>())
        override suspend fun toggleBookmark(messageUid: String): AppResult<Boolean> {
            toggled = messageUid; return AppResult.Success(true)
        }
        override fun observeSubjectCounts() = flowOf(emptyList<SubjectCountDto>())
        override fun observeFrequentTopics(limit: Int) = flowOf(listOfNotNull(conversation))
    }

    private class FakeXp : IGamificationRepository {
        var calls = 0
        var last: Triple<String, String, Int>? = null
        var amount = 2
        var failure: AppResult.Error? = null
        override suspend fun addXp(sourceType: String, sourceRefUid: String, xpAmount: Int): AppResult<Int> {
            calls++; last = Triple(sourceType, sourceRefUid, xpAmount)
            return failure ?: AppResult.Success(amount)
        }
        override suspend fun settleAttemptXp(attemptLocalId: Long, sourceType: String, xpAmount: Int): AppResult<Int> =
            error("History không chốt XP bài làm.")
        override suspend fun hasXpToday(sourceType: String, sourceRefUid: String) = false
        override fun observeXpStatus() = flowOf<XpStatusDto?>(null)
        override fun observeRewards() = flowOf(emptyList<LevelRewardDto>())
        override fun observeUserRewards() = flowOf(emptyList<UserRewardDto>())
        override suspend fun claimReward(rewardId: Long): AppResult<UserRewardDto> = AppResult.Error("NO_DATA", "")
        override suspend fun getLeaderboard(): AppResult<LeaderboardDto> = AppResult.Error("NO_DATA", "")
    }
}
