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
    /** Kỳ lịch ngay trước, không lấy 30 ngày cố định cho tháng. */
    fun previous(period: ProgressPeriod): ProgressWindow? {
        val from = fromMillis ?: return null
        if (period == ProgressPeriod.ALL) return null
        val first = DateUtils.toVnDate(from)
        val previous = if (period == ProgressPeriod.WEEK) first.minusWeeks(1) else first.minusMonths(1)
        return ProgressWindow(previous.atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli(), from)
    }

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
    val hasCurrentActivity: Boolean get() = statistics.totalQuestions > 0L || statistics.completedAttempts > 0L ||
        statistics.answerReviewTimeMillis > 0L || statistics.totalXp != 0L
    // Kỳ hiện tại chưa học vẫn cần hiển thị 0 và chênh lệch thật khi kỳ trước có hoạt động.
    val isEmpty: Boolean get() = !hasCurrentActivity && baseline == null
    /** Chỉ so sánh khi kỳ trước có hoạt động đã lưu; không biến thiếu dữ liệu thành số 0. */
    val baseline get() = statistics.previousPeriod?.takeIf { it.hasActivity }
    val questionDelta: Long? get() = baseline?.let { statistics.totalQuestions - it.totalQuestions }
    val xpDelta: Long? get() = baseline?.let { statistics.totalXp - it.totalXp }
    val accuracyDelta: Double? get() = baseline?.takeIf { it.totalAnswers > 0 }?.let { previous ->
        accuracyPercent?.let { it - 100.0 * previous.correctAnswers / previous.totalAnswers }
    }
    val accuracyPercent: Double? get() = statistics.totalAnswers.takeIf { it > 0 }?.let {
        statistics.correctAnswers.toDouble() * 100.0 / it
    }
}
