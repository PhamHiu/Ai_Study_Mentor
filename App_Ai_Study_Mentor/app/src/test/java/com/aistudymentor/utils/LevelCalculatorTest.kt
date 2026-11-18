package com.aistudymentor.utils

import org.junit.Assert.*
import org.junit.Test

class LevelCalculatorTest {
    @Test fun boundariesAndGrowth() {
        for ((xp, level) in listOf(0L to 1, 99L to 1, 100L to 2, 249L to 2,
            250L to 3, 500L to 4, 1000L to 5, 1999L to 5, 2000L to 6, 4000L to 7)) {
            assertEquals("XP=$xp", level, LevelCalculator.calculate(xp).level)
        }
    }

    @Test fun progressUsesDistanceBetweenMilestones() {
        val p = LevelCalculator.calculate(117)
        assertEquals(100L, p.currentLevelMinXp)
        assertEquals(250L, p.nextLevelMinXp)
        assertEquals(17L, p.earnedInLevel(117))
        assertEquals(133L, p.remainingToNext(117))
    }

    @Test fun customThresholdsAndInvalidConfig() {
        assertEquals(3, LevelCalculator.calculate(30, listOf(10, 30)).level)
        assertEquals(60L, LevelCalculator.calculate(30, listOf(10, 30)).nextLevelMinXp)
        for (values in listOf(emptyList(), listOf(0L, 10), listOf(100L, 50), listOf(100L, 100))) {
            assertEquals(2, LevelCalculator.calculate(117, values).level)
        }
    }

    @Test fun hugeXpDoesNotOverflowOrLoopForever() {
        val p = LevelCalculator.calculate(Long.MAX_VALUE)
        assertTrue(p.level > 5)
        assertTrue(p.currentLevelMinXp > 0)
        assertNull(p.nextLevelMinXp)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeTotal() { LevelCalculator.calculate(-1) }
}
