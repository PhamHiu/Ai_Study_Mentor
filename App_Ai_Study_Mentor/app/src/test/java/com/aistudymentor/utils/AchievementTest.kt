package com.aistudymentor.utils

import org.junit.Assert.*
import org.junit.Test

class AchievementTest {
    @Test fun eachRuleUsesItsOwnThresholdAndClampsValues() {
        val complete = AchievementStats(7, 100, 1, 10, 1, 5)
        for (rule in Achievement.entries) {
            assertEquals(rule.name, rule.target, rule.progress(complete))
            assertEquals(rule.name, 0L, rule.progress(AchievementStats(-1, -1, -1, -1, -1, -1)))
            assertEquals(rule.name, rule.target, rule.progress(AchievementStats(
                Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE)))
        }
        assertEquals(6L, Achievement.STREAK_7.progress(AchievementStats(longestStreak = 6)))
        assertEquals(99L, Achievement.QUESTIONS_100.progress(AchievementStats(successfulQuestions = 99)))
        assertEquals(9L, Achievement.MATH_MASTER.progress(AchievementStats(mathQuizzes = 9)))
        assertEquals(4L, Achievement.EXPLORER.progress(AchievementStats(subjects = 4)))
        assertEquals(0L, Achievement.PERFECT.progress(AchievementStats(successfulQuestions = 1000)))
    }

    @Test fun streakUsesUniqueSortedDaysKeepsLongestRunAndHandlesLeapYear() {
        assertEquals(0L, Achievement.longestStreak(emptyList()))
        assertEquals(3L, Achievement.longestStreak(listOf("2024-03-01", "bad", "2024-02-29",
            "2024-02-28", "2024-02-29", "2024-03-05")))
        assertEquals(7L, Achievement.longestStreak((1..7).map { "2026-11-0$it" } + "2026-11-10"))
    }

    @Test fun codesAndIdsAreUniqueAndLegacyLevelBadgesKeepTheirOwnRules() {
        assertEquals(6, Achievement.entries.map { it.rewardValue }.distinct().size)
        assertEquals(6, Achievement.entries.map { it.defaultRewardId }.distinct().size)
        assertFalse(Achievement.isAchievement("badge", "badge_diligent"))
        assertFalse(Achievement.isAchievement("avatar", "badge_streak_7"))
        assertFalse(Achievement.isAchievement("badge", null))
        assertTrue(Achievement.isAchievement("badge", "badge_night_owl"))
    }
}
