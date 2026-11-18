package com.aistudymentor.usecase.progress

import com.aistudymentor.data.remote.dto.progress.ProgressSummaryDto
import com.aistudymentor.utils.DateUtils
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters
import kotlinx.serialization.Serializable

@Serializable
enum class ProgressPeriod { WEEK, MONTH, ALL }

/** Mốc UTC [fromMillis, untilMillis); nhãn lịch và biểu đồ dùng ngày Việt Nam. */
@Serializable
data class ProgressWindow(val fromMillis: Long?, val untilMillis: Long?) {
    companion object {
        /** Dùng chung cho số liệu và nhận xét, tránh hai luồng tính kỳ khác nhau. */
        fun forPeriod(period: ProgressPeriod, now: Long): ProgressWindow {
            val today = DateUtils.toVnDate(now)
            val from = when (period) {
                ProgressPeriod.WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                ProgressPeriod.MONTH -> today.withDayOfMonth(1)
                ProgressPeriod.ALL -> return ProgressWindow(null, null)
            }
            val until = if (period == ProgressPeriod.WEEK) from.plusWeeks(1) else from.plusMonths(1)
            return ProgressWindow(from.atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli(),
                until.atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli())
        }
    }
}

data class ProgressSummary(
    val period: ProgressPeriod,
    val window: ProgressWindow,
    val statistics: ProgressSummaryDto
) {
    val isEmpty: Boolean get() = statistics.totalQuestions == 0L && statistics.completedAttempts == 0L
    val accuracyPercent: Double? get() = statistics.totalAnswers.takeIf { it > 0 }?.let {
        statistics.correctAnswers.toDouble() * 100.0 / it
    }
}
