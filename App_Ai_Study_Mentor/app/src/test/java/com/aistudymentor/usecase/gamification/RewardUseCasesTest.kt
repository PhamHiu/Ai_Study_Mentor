package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.remote.dto.config.LevelRewardDto
import com.aistudymentor.data.remote.dto.gamification.LeaderboardDto
import com.aistudymentor.data.remote.dto.gamification.XpStatusDto
import com.aistudymentor.data.remote.dto.record.UserRewardDto
import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

class RewardUseCasesTest {
    private val repository = FakeRepository()

    @Test fun performanceBadgesAreNotDuplicatedInTheLevelRewardCollection(): Unit = runBlocking {
        repository.catalog.value = listOf(
            reward(3, 4).copy(rewardType = "badge", rewardValue = "badge_diligent"),
            reward(3601, 1).copy(rewardType = "badge", rewardValue = "badge_streak_7"),
            reward(8, 3).copy(rewardType = "badge", rewardValue = "server_level_badge"))
        repository.owned.value = listOf(owned(3601, "claimed"))
        assertEquals(listOf(8L, 3L), GetRewardsUseCase(repository)().first().map { it.reward.rewardId })
        assertTrue(repository.claims.isEmpty())
    }

    @Test fun combinesThreeStatesAndSortsByLevelThenId() = runBlocking {
        repository.catalog.value = listOf(reward(3, 4), reward(2, 2), reward(1, 2))
        repository.owned.value = listOf(owned(1, "unclaimed"), owned(3, "claimed"))
        val items = GetRewardsUseCase(repository)().first()
        assertEquals(listOf(1L, 2L, 3L), items.map { it.reward.rewardId })
        assertEquals(listOf(RewardAvailability.AVAILABLE, RewardAvailability.LOCKED, RewardAvailability.CLAIMED),
            items.map { it.availability })
        assertTrue(repository.claims.isEmpty())
    }

    @Test fun roomStateChangesUpdateSameSubscription() = runBlocking {
        repository.catalog.value = listOf(reward(1, 2))
        val events = Channel<List<RewardItem>>(Channel.UNLIMITED)
        val job = launch { GetRewardsUseCase(repository)().collect { events.send(it) } }
        try {
            assertEquals(RewardAvailability.LOCKED, withTimeout(3000) { events.receive() }.single().availability)
            repository.owned.value = listOf(owned(1, "unclaimed"))
            assertEquals(RewardAvailability.AVAILABLE, withTimeout(3000) { events.receive() }.single().availability)
            repository.owned.value = listOf(owned(1, "claimed"))
            assertEquals(RewardAvailability.CLAIMED, withTimeout(3000) { events.receive() }.single().availability)
        } finally { job.cancelAndJoin() }
    }

    @Test fun missingCatalogRowsAndUnknownStatusesDoNotOfferClaim() = runBlocking {
        repository.owned.value = listOf(owned(99, "claimed"))
        assertTrue(GetRewardsUseCase(repository)().first().isEmpty())
        repository.catalog.value = listOf(reward(1, 2))
        repository.owned.value = listOf(owned(1, "unknown"))
        assertEquals(RewardAvailability.LOCKED, GetRewardsUseCase(repository)().first().single().availability)
    }

    @Test fun invalidRewardIdsAreRejectedBeforeRepository() = runBlocking {
        val claim = ClaimRewardUseCase(repository)
        for (id in listOf(0L, -1L)) {
            assertEquals(AppConstants.ErrorCode.VALIDATION, (claim(id) as AppResult.Error).code)
        }
        assertTrue(repository.claims.isEmpty())
    }

    @Test fun claimReturnsRepositoryResultWithoutEquippingOrChangingXp() = runBlocking {
        val result = ClaimRewardUseCase(repository)(1)
        assertSame(repository.result, result)
        assertEquals(listOf(1L), repository.claims)
        assertEquals(119L, GetXpStatusUseCase(repository)().first()!!.totalXp)
    }

    @Test fun repositoryErrorsAndCancellationArePreserved() = runBlocking {
        val claim = ClaimRewardUseCase(repository)
        repository.result = AppResult.Error(AppConstants.ErrorCode.FORBIDDEN, "locked")
        assertSame(repository.result, claim(1))
        repository.cancel = true
        try {
            claim(1)
            fail("Expected cancellation")
        } catch (expected: CancellationException) {
            assertEquals(2, repository.claims.size)
        }
    }

    @Test fun xpStatusPreservesMissingProfileAndRoomUpdates() = runBlocking {
        repository.xp.value = null
        assertNull(GetXpStatusUseCase(repository)().first())
        repository.xp.value = XpStatusDto(250, 3, 250, 500, 2, 5)
        assertEquals(3, GetXpStatusUseCase(repository)().first()!!.level)
    }

    private fun reward(id: Long, level: Int) = LevelRewardDto(id, level, "Reward $id", rewardType = "avatar")
    private fun owned(id: Long, status: String) = UserRewardDto(id, status, "2026-11-16T00:00:00Z")

    private class FakeRepository : IGamificationRepository {
        val catalog = MutableStateFlow<List<LevelRewardDto>>(emptyList())
        val owned = MutableStateFlow<List<UserRewardDto>>(emptyList())
        val xp = MutableStateFlow<XpStatusDto?>(XpStatusDto(119, 2, 100, 250, 3, 5))
        val claims = mutableListOf<Long>()
        var result: AppResult<UserRewardDto> =
            AppResult.Success(UserRewardDto(1, "claimed", "2026-11-16T00:00:00Z", "2026-11-16T01:00:00Z"))
        var cancel = false
        override fun observeXpStatus(): Flow<XpStatusDto?> = xp
        override fun observeRewards(): Flow<List<LevelRewardDto>> = catalog
        override fun observeUserRewards(): Flow<List<UserRewardDto>> = owned
        override suspend fun claimReward(rewardId: Long): AppResult<UserRewardDto> {
            claims += rewardId
            if (cancel) throw CancellationException("cancel test")
            return result
        }
        override suspend fun addXp(sourceType: String, sourceRefUid: String, xpAmount: Int): AppResult<Int> =
            error("Reward không cộng XP")
        override suspend fun settleAttemptXp(attemptLocalId: Long, sourceType: String, xpAmount: Int): AppResult<Int> =
            error("Reward không nộp bài")
        override suspend fun hasXpToday(sourceType: String, sourceRefUid: String): Boolean = error("Không dùng")
        override suspend fun getLeaderboard(): AppResult<LeaderboardDto> = error("Reward không gọi server")
    }
}
