package com.aistudymentor.usecase.progress

import com.aistudymentor.data.remote.dto.progress.ProgressSummaryDto
import com.aistudymentor.data.repository.IProgressRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class GetProgressSummaryUseCaseTest {
    private val empty = ProgressSummaryDto(0, emptyList(), 0, 0, 0, 0, emptyList())
    private val repository = FakeProgress()
    private fun useCase(now: String) = GetProgressSummaryUseCase(repository,
        Clock.fixed(Instant.parse(now), ZoneOffset.UTC))

    @Test fun sundayNightUtcAlreadyStartsMondayWeekInVietnam() = runBlocking {
        val result = useCase("2026-11-15T17:00:00Z")(ProgressPeriod.WEEK).first()
        assertEquals(epoch("2026-11-15T17:00:00Z"), result.window.fromMillis)
        assertEquals(epoch("2026-11-22T17:00:00Z"), result.window.untilMillis)
        assertEquals(result.window, repository.request)
    }

    @Test fun sundayBeforeVnMidnightStillBelongsToPreviousWeek() = runBlocking {
        val result = useCase("2026-11-15T16:59:59Z")(ProgressPeriod.WEEK).first()
        assertEquals(epoch("2026-11-08T17:00:00Z"), result.window.fromMillis)
        assertEquals(epoch("2026-11-15T17:00:00Z"), result.window.untilMillis)
    }

    @Test fun monthUsesCalendarBoundariesAndLeapDay() = runBlocking {
        val result = useCase("2028-02-29T12:00:00Z")(ProgressPeriod.MONTH).first()
        assertEquals(epoch("2028-01-31T17:00:00Z"), result.window.fromMillis)
        assertEquals(epoch("2028-02-29T17:00:00Z"), result.window.untilMillis)
    }

    @Test fun allTimePassesUnboundedRangeAndNoAnswersMeansUnknownAccuracy() = runBlocking {
        val result = useCase("2026-12-31T18:00:00Z")(ProgressPeriod.ALL).first()
        assertEquals(ProgressWindow(null, null), repository.request)
        assertTrue(result.isEmpty)
        assertNull(result.accuracyPercent)
        repository.statistics.value = empty.copy(totalQuestions = 1)
        val questionsOnly = useCase("2026-12-31T18:00:00Z")(ProgressPeriod.ALL).first()
        assertFalse(questionsOnly.isEmpty)
        assertNull(questionsOnly.accuracyPercent)
    }

    @Test fun sameSubscriptionReceivesRoomStatisticsChanges() = runBlocking {
        val events = Channel<ProgressSummary>(Channel.UNLIMITED)
        val job = launch { useCase("2026-11-16T00:00:00Z")(ProgressPeriod.WEEK).collect { events.send(it) } }
        try {
            assertTrue(withTimeout(3000) { events.receive() }.isEmpty)
            repository.statistics.value = empty.copy(completedAttempts = 3, totalAnswers = 4,
                correctAnswers = 3, reviewTimeMillis = 120000)
            val next = withTimeout(3000) { events.receive() }
            assertEquals(75.0, next.accuracyPercent!!, 0.001)
            assertEquals(120000L, next.statistics.reviewTimeMillis)
        } finally { job.cancelAndJoin() }
    }

    @Test fun repositoryFailureIsNotConvertedToFakeZeroStatistics() = runBlocking {
        val failing = object : IProgressRepository {
            override fun observeSummary(fromMillis: Long?, untilMillis: Long?): Flow<ProgressSummaryDto> =
                flow { throw IllegalStateException("Room unavailable") }
        }
        try {
            GetProgressSummaryUseCase(failing)(ProgressPeriod.ALL).first()
            fail("Phải để ViewModel hiển thị lỗi / thử lại")
        } catch (expected: IllegalStateException) { assertEquals("Room unavailable", expected.message) }
    }

    private fun epoch(value: String) = Instant.parse(value).toEpochMilli()
    private inner class FakeProgress : IProgressRepository {
        val statistics = MutableStateFlow(empty)
        var request: ProgressWindow? = null
        override fun observeSummary(fromMillis: Long?, untilMillis: Long?): Flow<ProgressSummaryDto> {
            request = ProgressWindow(fromMillis, untilMillis)
            return statistics
        }
    }
}
