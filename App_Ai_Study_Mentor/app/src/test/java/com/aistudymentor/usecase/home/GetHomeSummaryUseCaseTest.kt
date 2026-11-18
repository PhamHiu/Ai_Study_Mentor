package com.aistudymentor.usecase.home

import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.remote.dto.config.LevelRewardDto
import com.aistudymentor.data.remote.dto.gamification.LeaderboardDto
import com.aistudymentor.data.remote.dto.gamification.XpStatusDto
import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.data.remote.dto.history.SubjectCountDto
import com.aistudymentor.data.remote.dto.record.UserRewardDto
import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.data.repository.IHistoryRepository
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

class GetHomeSummaryUseCaseTest {
    private val xp = FakeXp()
    private val history = FakeHistory()
    private val useCase = GetHomeSummaryUseCase(xp, history)

    @Test fun combinesXpAndLimitedTopicsWithoutWriting() = runBlocking {
        val topics = listOf(topic(1), topic(2))
        history.topics.value = topics
        val home = useCase().first()!!
        assertEquals(117L, home.xp.totalXp)
        assertEquals(2, home.xp.level)
        assertEquals(3, home.xp.currentStreak)
        assertEquals(topics, home.topics)
        assertEquals(3, history.requestedLimit)
        assertEquals(17L, home.earnedInLevel)
        assertEquals(150L, home.levelSpan)
        assertEquals(133L, home.remainingToNext)
        assertEquals(11, home.progressPercent) // 17 / 150, không phải 117 / 250.
    }

    @Test fun sameSubscriptionReceivesXpStreakAndTopicChanges() = runBlocking {
        val events = Channel<HomeSummary?>(Channel.UNLIMITED)
        val collector = launch { useCase().collect { events.send(it) } }
        try {
            withTimeout(3000) { events.receive() }
            xp.status.value = XpStatusDto(250, 3, 250, 500, 4, 5)
            val next = withTimeout(3000) { events.receive() }!!
            assertEquals(3, next.xp.level)
            assertEquals(4, next.xp.currentStreak)
            assertEquals(0, next.progressPercent)
            history.topics.value = listOf(topic(7))
            assertEquals(7L, withTimeout(3000) { events.receive() }!!.topics.single().localId)
        } finally { collector.cancelAndJoin() }
    }

    @Test fun missingProfileIsNullButZeroXpAndNoTopicsRemainValid() = runBlocking {
        xp.status.value = null
        assertNull(useCase().first())
        xp.status.value = XpStatusDto(0, 1, 0, 100, 0, 0)
        val home = useCase().first()!!
        assertTrue(home.topics.isEmpty())
        assertEquals(0, home.progressPercent)
        assertEquals(100L, home.remainingToNext)
    }

    @Test fun resubscriptionReadsLatestValuesAfterLeavingHome() = runBlocking {
        assertEquals(117L, useCase().first()!!.xp.totalXp)
        xp.status.value = xp.status.value!!.copy(totalXp = 119)
        assertEquals(119L, useCase().first()!!.xp.totalXp)
    }

    @Test fun largeXpAndLastRepresentableLevelDoNotOverflowProgress() {
        val nearLimit = HomeSummary(
            XpStatusDto(Long.MAX_VALUE - Long.MAX_VALUE / 4, 60, Long.MAX_VALUE / 2, Long.MAX_VALUE, 0, 0),
            emptyList()
        )
        assertEquals(50, nearLimit.progressPercent)
        assertTrue(nearLimit.remainingToNext!! > 0)
        val last = nearLimit.copy(xp = nearLimit.xp.copy(totalXp = Long.MAX_VALUE, nextLevelMinXp = null))
        assertEquals(100, last.progressPercent)
        assertNull(last.remainingToNext)
    }

    private fun topic(id: Long) = HistoryItemDto(id, "topic-$id", "Chủ đề $id", "MATH", null, 2,
        "2026-11-16T00:00:00Z", "2026-11-16T00:00:00Z")

    private class FakeXp : IGamificationRepository {
        val status = MutableStateFlow<XpStatusDto?>(XpStatusDto(117, 2, 100, 250, 3, 5))
        override fun observeXpStatus(): Flow<XpStatusDto?> = status
        override suspend fun addXp(sourceType: String, sourceRefUid: String, xpAmount: Int): AppResult<Int> =
            error("Home chỉ đọc")
        override suspend fun settleAttemptXp(attemptLocalId: Long, sourceType: String, xpAmount: Int): AppResult<Int> =
            error("Home không nộp bài")
        override suspend fun hasXpToday(sourceType: String, sourceRefUid: String): Boolean = error("Không dùng")
        override fun observeRewards(): Flow<List<LevelRewardDto>> = error("Không dùng")
        override fun observeUserRewards(): Flow<List<UserRewardDto>> = error("Không dùng")
        override suspend fun claimReward(rewardId: Long): AppResult<UserRewardDto> = error("Home không nhận thưởng")
        override suspend fun getLeaderboard(): AppResult<LeaderboardDto> = error("Home không gọi server")
    }

    private class FakeHistory : IHistoryRepository {
        val topics = MutableStateFlow<List<HistoryItemDto>>(emptyList())
        var requestedLimit = 0
        override fun observeFrequentTopics(limit: Int): Flow<List<HistoryItemDto>> {
            requestedLimit = limit
            return topics
        }
        override fun searchHistory(query: String, subject: String?): Flow<List<HistoryItemDto>> = error("Không dùng")
        override fun observeConversation(conversationLocalId: Long): Flow<HistoryItemDto?> = error("Không dùng")
        override fun observeMessages(conversationLocalId: Long): Flow<List<MessageEntity>> = error("Không dùng")
        override fun observeBookmarks(): Flow<List<MessageEntity>> = error("Không dùng")
        override fun observeSubjectCounts(): Flow<List<SubjectCountDto>> = error("Không dùng")
        override suspend fun toggleBookmark(messageUid: String): AppResult<Boolean> = error("Home chỉ đọc")
    }
}
