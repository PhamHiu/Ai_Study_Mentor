package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.repository.IRewardAvatarRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.RewardAvatar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class EquipAvatarUseCaseTest {
    @Test fun invalidIdsNeverReachRepository(): Unit = runBlocking {
        val repository = FakeRepository()
        for (id in listOf(0L, -1L, Long.MIN_VALUE)) {
            assertEquals(AppConstants.ErrorCode.VALIDATION,
                (EquipAvatarUseCase(repository)(id) as AppResult.Error).code)
        }
        assertTrue(repository.calls.isEmpty())
    }

    @Test fun resetAndValidIdsPreserveRepositoryErrorsAndCancellation(): Unit = runBlocking {
        val repository = FakeRepository()
        val useCase = EquipAvatarUseCase(repository)
        assertTrue(useCase(null) is AppResult.Success)
        repository.result = AppResult.Error(AppConstants.ErrorCode.FORBIDDEN, "Chưa nhận")
        assertSame(repository.result, useCase(4))
        repository.cancel = true
        try { useCase(1); fail("Cancellation must propagate") }
        catch (_: CancellationException) { }
        assertEquals(listOf(null, 4L, 1L), repository.calls)
    }

    @Test fun avatarUrisAreStableAndDoNotAcceptUnknownOrExternalRewards() {
        assertEquals("android.resource://com.aistudymentor/drawable/ic_d_owl", RewardAvatar.OWL.uri)
        for (avatar in RewardAvatar.entries) {
            assertEquals(avatar, RewardAvatar.fromValue(avatar.rewardValue))
            assertEquals(avatar, RewardAvatar.fromUri(avatar.uri))
        }
        assertNull(RewardAvatar.fromValue("server_avatar"))
        assertNull(RewardAvatar.fromValue(null))
        assertNull(RewardAvatar.fromUri("https://example.com/avatar.png"))
        assertNull(RewardAvatar.fromUri(null))
    }

    private class FakeRepository : IRewardAvatarRepository {
        val calls = mutableListOf<Long?>()
        var result: AppResult<Unit> = AppResult.Success(Unit)
        var cancel = false
        override suspend fun equipAvatar(rewardId: Long?): AppResult<Unit> {
            calls += rewardId
            if (cancel) throw CancellationException()
            return result
        }
    }
}
