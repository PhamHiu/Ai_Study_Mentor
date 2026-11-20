package com.aistudymentor.utils

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class AnswerReviewTimerTest {
    private val wall = Instant.parse("2026-11-17T12:00:00Z").toEpochMilli()
    private fun List<AnswerReviewSlice>.duration() = sumOf { it.endedAt - it.startedAt }

    @Test fun checkpointsEveryFiveSecondsAndFlushesLastFractionOnce() {
        val timer = AnswerReviewTimer()
        val output = mutableListOf<AnswerReviewSlice>()
        for (second in 0L..6L) output += timer.sample("a", second * 1000, wall + second * 1000)
        output += timer.sample(null, 6500, wall + 6500)
        output += timer.sample(null, 6500, wall + 6500)
        assertEquals(6500L, output.duration())
        assertEquals(listOf(5000L, 1500L), output.map { it.endedAt - it.startedAt })
        assertEquals(output.size, output.map { it.uid }.distinct().size)
    }

    @Test fun previewUserPendingAndNewAnswersAreNotEligible() {
        val timer = AnswerReviewTimer()
        assertTrue((0L..9).flatMap { timer.sample(null, it * 1000, wall + it * 1000) }.isEmpty())
    }

    @Test fun pauseFocusLossAndScreenOffDoNotCountGapOnResume() {
        val timer = AnswerReviewTimer()
        val output = mutableListOf<AnswerReviewSlice>()
        timer.sample("a", 0, wall)
        timer.sample("a", 1000, wall + 1000)
        output += timer.sample(null, 2000, wall + 2000)
        timer.sample("a", 3600000, wall + 3600000)
        timer.sample("a", 3601000, wall + 3601000)
        output += timer.sample(null, 3601500, wall + 3601500)
        assertEquals(3500L, output.duration())
    }

    @Test fun missingLifecycleOrLongMainThreadStallDoesNotInventReadingMinutes() {
        val timer = AnswerReviewTimer()
        timer.sample("a", 0, wall)
        timer.sample("a", 1000, wall + 1000)
        val beforeStall = timer.sample("a", 120000, wall + 120000)
        val afterStall = timer.sample(null, 121000, wall + 121000)
        assertEquals(2000L, (beforeStall + afterStall).duration())
    }

    @Test fun wallClockJumpIsNotDuration() {
        val timer = AnswerReviewTimer()
        timer.sample("a", 0, wall)
        assertTrue(timer.sample("a", 1000, wall + 3600000).isEmpty())
        val output = timer.sample(null, 2000, wall + 3601000)
        assertEquals(1000L, output.duration())
    }

    @Test fun switchingVisibleAnswerFlushesWithoutDoubleCounting() {
        val timer = AnswerReviewTimer()
        timer.sample("a", 0, wall)
        val a = timer.sample("b", 1000, wall + 1000)
        val b = timer.sample(null, 2000, wall + 2000)
        assertEquals(listOf("a", "b"), (a + b).map { it.messageUid })
        assertEquals(2000L, (a + b).duration())
    }

    @Test fun overlappingWindowsAreUnionedAndInvalidRangesIgnored() {
        val days = answerReviewByDay(listOf(wall to wall + 3000, wall + 1000 to wall + 5000,
            wall + 5000 to wall + 6000, wall + 100 to wall, -1L to 0L))
        assertEquals(6000L, days.values.single())
    }

    @Test fun midnightVietnamSplitsActualTimeBetweenTwoDays() {
        val midnight = Instant.parse("2026-11-17T17:00:00Z").toEpochMilli()
        val days = answerReviewByDay(listOf(midnight - 1500 to midnight + 2500))
        assertEquals(mapOf("2026-11-17" to 1500L, "2026-11-18" to 2500L), days)
    }
}
