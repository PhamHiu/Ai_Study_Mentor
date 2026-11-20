package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.remote.dto.gamification.AchievementDto
import com.aistudymentor.data.repository.IAchievementRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class GetAchievementsUseCaseTest {
    @Test fun roomUpdatesIncludingPermanentEarnedStateReachSameSubscriber(): Unit = runBlocking {
        val rows = MutableStateFlow<List<AchievementDto>>(emptyList())
        val repo = object : IAchievementRepository {
            override fun observeAchievements(): Flow<List<AchievementDto>> = rows
        }
        val events = Channel<List<AchievementDto>>(Channel.UNLIMITED)
        val job = launch { GetAchievementsUseCase(repo)().collect { events.send(it) } }
        try {
            assertTrue(withTimeout(3000) { events.receive() }.isEmpty())
            val badge = AchievementDto(3601, "badge_streak_7", "Chuỗi 7 ngày", "Điều kiện", 6, 7, null)
            rows.value = listOf(badge)
            assertFalse(withTimeout(3000) { events.receive() }.single().earned)
            rows.value = listOf(badge.copy(progress = 7, earnedAt = "2026-11-18T06:00:00Z"))
            assertTrue(withTimeout(3000) { events.receive() }.single().earned)
        } finally { job.cancelAndJoin() }
    }

    @Test fun errorsAndCancellationAreNotConvertedIntoFakeLockedBadges(): Unit = runBlocking {
        for (error in listOf(IllegalStateException("Room failed"), CancellationException("cancel"))) {
            val repo = object : IAchievementRepository {
                override fun observeAchievements(): Flow<List<AchievementDto>> = flow { throw error }
            }
            try { GetAchievementsUseCase(repo)().first(); fail("Expected failure") }
            catch (actual: Exception) { assertSame(error, actual) }
        }
    }
}
