package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.repository.IRewardThemeRepository
import com.aistudymentor.utils.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ThemeUseCasesTest {
    @Test fun invalidIdsDoNotReachStorage(): Unit = runBlocking {
        val repo = Fake()
        for (id in listOf(0L, -1L)) {
            assertEquals(AppConstants.ErrorCode.VALIDATION,
                (EquipThemeUseCase(repo)(id) as AppResult.Error).code)
        }
        assertTrue(repo.calls.isEmpty())
        assertNull(RewardTheme.fromRewardValue("default"))
        assertNull(RewardTheme.fromRewardValue("server_theme"))
        assertEquals(RewardTheme.OCEAN, RewardTheme.fromRewardValue("theme_ocean"))
        assertEquals(RewardTheme.GALAXY, RewardTheme.fromRewardValue("theme_galaxy"))
    }

    @Test fun resetErrorsAndCancellationArePreserved(): Unit = runBlocking {
        val repo = Fake()
        assertTrue(EquipThemeUseCase(repo)(null) is AppResult.Success)
        repo.result = AppResult.Error(AppConstants.ErrorCode.FORBIDDEN, "Chưa nhận")
        assertSame(repo.result, EquipThemeUseCase(repo)(2))
        repo.cancel = true
        try { EquipThemeUseCase(repo)(5); fail("Cancellation must propagate") }
        catch (_: CancellationException) { }
        assertEquals(listOf(null, 2L, 5L), repo.calls)
    }

    @Test fun observingDoesNotEquipOrClaim(): Unit = runBlocking {
        val repo = Fake()
        val observe = GetEquippedThemeUseCase(repo)
        assertEquals(RewardTheme.DEFAULT, observe().first())
        repo.theme.value = RewardTheme.GALAXY
        assertEquals(RewardTheme.GALAXY, observe().first())
        assertTrue(repo.calls.isEmpty())
    }

    private class Fake : IRewardThemeRepository {
        val theme = MutableStateFlow(RewardTheme.DEFAULT)
        val calls = mutableListOf<Long?>()
        var result: AppResult<Unit> = AppResult.Success(Unit)
        var cancel = false
        override fun observeTheme(): Flow<RewardTheme> = theme
        override suspend fun equipTheme(rewardId: Long?): AppResult<Unit> {
            calls += rewardId
            if (cancel) throw CancellationException()
            return result
        }
    }
}
