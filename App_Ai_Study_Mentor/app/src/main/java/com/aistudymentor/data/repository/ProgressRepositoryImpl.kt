package com.aistudymentor.data.repository

import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.remote.dto.history.SubjectCountDto
import com.aistudymentor.data.remote.dto.progress.ProgressSummaryDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Snapshot Room nhất quán; chỉ đọc, không gọi AI/server hoặc sửa dữ liệu của B/C. */
@Singleton
class ProgressRepositoryImpl @Inject constructor(private val db: AppDatabase) : IProgressRepository {
    override fun observeSummary(fromMillis: Long?, untilMillis: Long?): Flow<ProgressSummaryDto> {
        require(fromMillis == null || untilMillis == null || fromMillis < untilMillis) {
            "Khoảng thống kê phải có from < until."
        }
        return db.invalidationTracker.createFlow("messages", "conversations", "quiz_attempts", "quiz_answers", "questions")
            .map {
                db.withTransaction {
                    val questions = db.conversationDao().getProgressQuestions(fromMillis, untilMillis)
                    val attempts = db.attemptDao().getProgressAttempts(fromMillis, untilMillis)
                    val questionDays = questions.groupBy { it.date }
                    val attemptDays = attempts.associateBy { it.date }
                    val days = (questionDays.keys + attemptDays.keys).sorted().map { date ->
                        val attempt = attemptDays[date]
                        ProgressSummaryDto.DailyActivityDto(
                            date, questionDays[date].orEmpty().sumOf { it.questionCount },
                            attempt?.totalAnswers ?: 0, attempt?.correctAnswers ?: 0,
                            attempt?.reviewTimeMillis ?: 0
                        )
                    }
                    val subjects = questions.groupBy { it.subject }.map { (subject, rows) ->
                        SubjectCountDto(subject, rows.sumOf { it.questionCount })
                    }.sortedWith(compareByDescending<SubjectCountDto> { it.questionCount }.thenBy { it.subject })
                    ProgressSummaryDto(
                        questions.sumOf { it.questionCount }, subjects,
                        attempts.sumOf { it.completedAttempts }, attempts.sumOf { it.totalAnswers },
                        attempts.sumOf { it.correctAnswers }, attempts.sumOf { it.reviewTimeMillis }, days,
                        db.attemptDao().getProgressAccuracyByType(fromMillis, untilMillis)
                    )
                }
            }.distinctUntilChanged()
    }
}
