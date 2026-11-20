package com.aistudymentor.data.repository

import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.remote.dto.history.SubjectCountDto
import com.aistudymentor.data.remote.dto.progress.ProgressSummaryDto
import com.aistudymentor.data.remote.dto.progress.ProgressBaselineDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import javax.inject.Singleton

/** Snapshot Room nhất quán; chỉ đọc, không gọi AI/server hoặc sửa dữ liệu của B/C. */
@Singleton
class ProgressRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val files: com.aistudymentor.data.local.file.ProgressJsonStore
) : IProgressRepository {
    override fun observeSummary(fromMillis: Long?, untilMillis: Long?): Flow<ProgressSummaryDto> {
        require(fromMillis == null || untilMillis == null || fromMillis < untilMillis) {
            "Khoảng thống kê phải có from < until."
        }
        return observeSnapshot { readSummary(fromMillis, untilMillis) }
    }

    override fun observePeriodSummary(fromMillis: Long, untilMillis: Long,
        previousFromMillis: Long, previousUntilMillis: Long): Flow<ProgressSummaryDto> {
        require(fromMillis < untilMillis && previousFromMillis < previousUntilMillis &&
            previousUntilMillis == fromMillis) { "Hai kỳ phải liền kề, không chồng nhau." }
        return observeSnapshot {
            val current = readSummary(fromMillis, untilMillis)
            val previous = readSummary(previousFromMillis, previousUntilMillis)
            current.copy(previousPeriod = ProgressBaselineDto.from(previous))
        }
    }

    private fun observeSnapshot(read: suspend () -> ProgressSummaryDto): Flow<ProgressSummaryDto> =
        combine(db.invalidationTracker.createFlow("messages", "conversations", "quiz_attempts", "quiz_answers",
            "questions", "users", "xp_ledger"), files.changes) { _, _ -> db.withTransaction { read() } }
            .distinctUntilChanged().flowOn(Dispatchers.IO)

    /** Caller giữ transaction cho cả current + baseline, tránh trộn hai thời điểm nộp bài/XP. */
    private suspend fun readSummary(fromMillis: Long?, untilMillis: Long?): ProgressSummaryDto {
        val questions = db.conversationDao().getProgressQuestions(fromMillis, untilMillis)
        val attempts = db.attemptDao().getProgressAttempts(fromMillis, untilMillis)
        val owner = db.profileDao().get()?.userUid
        val intervals = owner?.let { files.reviewIntervals(it, fromMillis, untilMillis) }.orEmpty()
        val reviewDays = com.aistudymentor.utils.answerReviewByDay(intervals.map { it.startedAt to it.endedAt })
        val questionDays = questions.groupBy { it.date }
        val attemptDays = attempts.associateBy { it.date }
        val days = (questionDays.keys + attemptDays.keys + reviewDays.keys).sorted().map { date ->
            val attempt = attemptDays[date]
            ProgressSummaryDto.DailyActivityDto(
                date, questionDays[date].orEmpty().sumOf { it.questionCount },
                attempt?.totalAnswers ?: 0, attempt?.correctAnswers ?: 0,
                attempt?.reviewTimeMillis ?: 0, reviewDays[date] ?: 0
            )
        }
        val subjects = questions.groupBy { it.subject }.map { (subject, rows) ->
            SubjectCountDto(subject, rows.sumOf { it.questionCount })
        }.sortedWith(compareByDescending<SubjectCountDto> { it.questionCount }.thenBy { it.subject })
        return ProgressSummaryDto(
            questions.sumOf { it.questionCount }, subjects,
            attempts.sumOf { it.completedAttempts }, attempts.sumOf { it.totalAnswers },
            attempts.sumOf { it.correctAnswers }, attempts.sumOf { it.reviewTimeMillis }, days,
            db.attemptDao().getProgressAccuracyByType(fromMillis, untilMillis),
            reviewDays.values.sum(), db.gamificationDao().sumXpBetween(fromMillis, untilMillis)
        )
    }
}
