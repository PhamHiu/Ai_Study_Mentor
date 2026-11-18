package com.aistudymentor.utils

import java.time.LocalDate

/** F36: quy tắc giai đoạn 1, đã chốt trong README. Không có điều kiện theo level/total_xp. */
enum class Achievement(
    val rewardValue: String,
    val defaultRewardId: Long,
    val title: String,
    val condition: String,
    val target: Long
) {
    STREAK_7("badge_streak_7", 3601, "Chuỗi 7 ngày",
        "Có XP trong 7 ngày liên tiếp.", 7),
    QUESTIONS_100("badge_questions_100", 3602, "100 câu hỏi",
        "Có 100 câu hỏi được AI trả lời thành công và ghi XP.", 100),
    PERFECT("badge_perfect", 3603, "Điểm tuyệt đối",
        "Nộp một bài có đủ đáp án và đúng 100% số câu.", 1),
    MATH_MASTER("badge_math_master", 3604, "Bậc thầy Toán",
        "Hoàn thành 10 bài luyện tập Toán khác nhau, đúng ít nhất 80% số câu.", 10),
    NIGHT_OWL("badge_night_owl", 3605, "Cú đêm",
        "Nhận XP từ 22:00 đến trước 05:00, theo giờ Việt Nam.", 1),
    EXPLORER("badge_explorer", 3606, "Nhà thám hiểm",
        "Có câu hỏi AI được trả lời thành công ở 5 môn khác nhau.", 5);

    fun progress(stats: AchievementStats): Long = when (this) {
        STREAK_7 -> stats.longestStreak
        QUESTIONS_100 -> stats.successfulQuestions
        PERFECT -> stats.perfectQuizzes
        MATH_MASTER -> stats.mathQuizzes
        NIGHT_OWL -> stats.nightXpEntries
        EXPLORER -> stats.subjects
    }.coerceIn(0, target)

    companion object {
        fun fromRewardValue(value: String?): Achievement? = entries.firstOrNull { it.rewardValue == value }
        fun isAchievement(type: String, value: String?): Boolean =
            type == "badge" && fromRewardValue(value) != null

        /** Dùng ngày XP duy nhất; bỏ ngày không hợp lệ, không đếm nhiều lượt trong cùng ngày. */
        fun longestStreak(dates: List<String>): Long {
            var previous: LocalDate? = null
            var run = 0L
            var best = 0L
            for (date in dates.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.distinct().sorted()) {
                run = if (previous?.plusDays(1) == date) run + 1 else 1
                best = maxOf(best, run)
                previous = date
            }
            return best
        }
    }
}

data class AchievementStats(
    val longestStreak: Long = 0,
    val successfulQuestions: Long = 0,
    val perfectQuizzes: Long = 0,
    val mathQuizzes: Long = 0,
    val nightXpEntries: Long = 0,
    val subjects: Long = 0
)
