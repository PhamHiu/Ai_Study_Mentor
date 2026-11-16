package com.aistudymentor.utils

/** Hàm thuần tính mốc XP (06, Mục 3/6.1). Sau mốc cuối, mỗi mốc tiếp theo gấp đôi. */
object LevelCalculator {
    data class Progress(val level: Int, val currentLevelMinXp: Long, val nextLevelMinXp: Long?) {
        fun earnedInLevel(totalXp: Long): Long = (totalXp - currentLevelMinXp).coerceAtLeast(0)
        fun remainingToNext(totalXp: Long): Long? = nextLevelMinXp?.let { (it - totalXp).coerceAtLeast(0) }
    }

    /** Cấu hình lỗi / rỗng / không tăng dần ⇒ dùng toàn bộ mốc mặc định, không tự sắp lại. */
    fun thresholdsOrDefault(values: List<Long>): List<Long> =
        values.takeIf { it.isNotEmpty() && it.first() > 0 && it.zipWithNext().all { (a, b) -> b > a } }
            ?: AppConstants.Defaults.LEVEL_THRESHOLDS.map(Int::toLong)

    fun calculate(totalXp: Long, thresholds: List<Long> = emptyList()): Progress {
        require(totalXp >= 0) { "totalXp must be non-negative" }
        val milestones = thresholdsOrDefault(thresholds)
        var level = 1
        var current = 0L
        for (next in milestones) {
            if (totalXp < next) return Progress(level, current, next)
            current = next
            level++
        }
        while (current <= Long.MAX_VALUE / 2) {
            val next = current * 2
            if (totalXp < next) return Progress(level, current, next)
            current = next
            level++
        }
        return Progress(level, current, null)
    }
}
