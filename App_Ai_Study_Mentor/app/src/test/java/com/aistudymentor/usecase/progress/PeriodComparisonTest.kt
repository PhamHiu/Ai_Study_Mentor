package com.aistudymentor.usecase.progress

import com.aistudymentor.data.remote.dto.progress.ProgressSummaryDto
import com.aistudymentor.data.remote.dto.progress.ProgressBaselineDto
import com.aistudymentor.data.repository.IProgressRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class PeriodComparisonTest {
    private val empty = ProgressSummaryDto(0, emptyList(), 0, 0, 0, 0, emptyList())
    private fun epoch(text: String) = Instant.parse(text).toEpochMilli()
    private fun snapshot(data: ProgressSummaryDto) = ProgressSummary(ProgressPeriod.WEEK,
        ProgressWindow.forPeriod(ProgressPeriod.WEEK, epoch("2026-11-18T00:00:00Z")), data)

    @Test fun previousWeekIsAdjacentAcrossVietnamMidnight() {
        val window = ProgressWindow.forPeriod(ProgressPeriod.WEEK, epoch("2026-11-15T17:00:00Z"))
        val previous = window.previous(ProgressPeriod.WEEK)!!
        assertEquals(epoch("2026-11-08T17:00:00Z"), previous.fromMillis)
        assertEquals(window.fromMillis, previous.untilMillis)
        val beforeMonday = ProgressWindow.forPeriod(ProgressPeriod.WEEK, epoch("2026-11-15T16:59:59Z"))
        assertEquals(previous, beforeMonday)
    }

    @Test fun previousMonthUsesCalendarLengthLeapFebruaryAndYearBoundary() {
        val march = ProgressWindow.forPeriod(ProgressPeriod.MONTH, epoch("2028-03-01T00:00:00Z"))
        val february = march.previous(ProgressPeriod.MONTH)!!
        assertEquals(epoch("2028-01-31T17:00:00Z"), february.fromMillis)
        assertEquals(epoch("2028-02-29T17:00:00Z"), february.untilMillis)
        val january = ProgressWindow.forPeriod(ProgressPeriod.MONTH, epoch("2027-01-01T00:00:00Z"))
        assertEquals(epoch("2026-11-30T17:00:00Z"), january.previous(ProgressPeriod.MONTH)!!.fromMillis)
        assertEquals(january.fromMillis, january.previous(ProgressPeriod.MONTH)!!.untilMillis)
        assertNull(ProgressWindow(null, null).previous(ProgressPeriod.ALL))
    }

    @Test fun deltasUseAbsoluteCountsAndPercentagePointsNotPercentChange() {
        val data = empty.copy(totalQuestions = 10, totalAnswers = 10, correctAnswers = 8, totalXp = 50,
            previousPeriod = ProgressBaselineDto(4, 10, 7, 30, true))
        val result = snapshot(data)
        assertEquals(6L, result.questionDelta)
        assertEquals(20L, result.xpDelta)
        assertEquals(10.0, result.accuracyDelta!!, 0.001)
        val lower = snapshot(data.copy(totalQuestions = 2, totalXp = 5, correctAnswers = 2))
        assertEquals(-2L, lower.questionDelta)
        assertEquals(-25L, lower.xpDelta)
        assertEquals(-50.0, lower.accuracyDelta!!, 0.001)
    }

    @Test fun noActivityIsUnavailableAndZeroAnswersAreNeverFakeZeroAccuracy() {
        val current = empty.copy(totalQuestions = 2, totalXp = 5,
            previousPeriod = ProgressBaselineDto(0, 0, 0, 0, false))
        assertNull(snapshot(current).questionDelta)
        assertNull(snapshot(current).xpDelta)
        assertNull(snapshot(current).accuracyDelta)
        val partial = snapshot(current.copy(previousPeriod = ProgressBaselineDto(1, 0, 0, 0, true)))
        assertEquals(1L, partial.questionDelta)
        assertEquals(5L, partial.xpDelta)
        assertNull(partial.accuracyDelta)
        val currentMissing = snapshot(current.copy(previousPeriod = ProgressBaselineDto(1, 4, 2, 0, true)))
        assertNull(currentMissing.accuracyDelta)
    }

    @Test fun priorOnlyPeriodStillShowsHonestZeroAndXpOnlyIsNotEmpty() {
        val priorOnly = snapshot(empty.copy(previousPeriod = ProgressBaselineDto(3, 2, 1, 12, true)))
        assertFalse(priorOnly.isEmpty)
        assertFalse(priorOnly.hasCurrentActivity)
        assertEquals(-3L, priorOnly.questionDelta)
        assertEquals(-12L, priorOnly.xpDelta)
        assertNull(priorOnly.accuracyDelta)
        assertFalse(snapshot(empty.copy(totalXp = 5)).isEmpty)
        assertTrue(snapshot(empty).isEmpty)
    }

    @Test fun useCaseRequestsBothAdjacentWindowsAndSkipsBaselineForAll(): Unit = runBlocking {
        var pair: List<Long>? = null
        var single: ProgressWindow? = null
        val repository = object : IProgressRepository {
            override fun observeSummary(fromMillis: Long?, untilMillis: Long?): Flow<ProgressSummaryDto> {
                single = ProgressWindow(fromMillis, untilMillis)
                return flowOf(empty)
            }
            override fun observePeriodSummary(fromMillis: Long, untilMillis: Long,
                previousFromMillis: Long, previousUntilMillis: Long): Flow<ProgressSummaryDto> {
                pair = listOf(fromMillis, untilMillis, previousFromMillis, previousUntilMillis)
                return flowOf(empty.copy(totalXp = 5, previousPeriod = ProgressBaselineDto(0,0,0,0,false)))
            }
        }
        val now = epoch("2026-11-18T00:00:00Z")
        val useCase = GetProgressSummaryUseCase(repository, Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC))
        val result = useCase(ProgressPeriod.WEEK).first()
        val current = result.window
        val previous = current.previous(ProgressPeriod.WEEK)!!
        assertEquals(listOf(current.fromMillis, current.untilMillis, previous.fromMillis, previous.untilMillis), pair)
        assertEquals(5L, result.statistics.totalXp)
        assertNull(single)
        pair = null
        assertNull(useCase(ProgressPeriod.ALL).first().statistics.previousPeriod)
        assertEquals(ProgressWindow(null, null), single)
        assertNull(pair)
    }
}
