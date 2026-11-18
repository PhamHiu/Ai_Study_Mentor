package com.aistudymentor.usecase.game

import com.aistudymentor.data.local.dao.QuizStatsRow
import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.data.local.entity.QuizAttemptEntity
import com.aistudymentor.data.local.entity.QuizEntity
import com.aistudymentor.data.remote.dto.game.CreateGameRequestDto

/*
 * Kiểu dữ liệu UseCase nhóm Game trả cho ViewModel (chủ: C).
 */

/** 1 màn trong thư viện / bản đồ màn, kèm số liệu làm bài. */
data class StageCard(
    val quizLocalId: Long,
    /** Thứ tự màn trong game, bắt đầu từ 0. */
    val index: Int,
    val title: String?,
    val difficulty: String,
    val totalPoints: Double,
    val timeLimitMinutes: Int?,
    val xpReward: Int,
    val questionCount: Int,
    val doneCount: Int,
    val bestScore: Double?,
    val bestCorrect: Int?,
    val lastDoneAttemptLocalId: Long?,
    val rewardedXp: Int?,
    val inProgressAttemptLocalId: Long?,
    val inProgressAnswered: Int
) {
    val isDone: Boolean get() = doneCount > 0
    val isInProgress: Boolean get() = inProgressAttemptLocalId != null

    /** Tiến độ hiển thị trên thanh: đã xong = 1; đang làm = số câu đã trả lời / tổng câu; chưa làm = 0. */
    val progress: Float
        get() = when {
            isDone -> 1f
            isInProgress && questionCount > 0 -> inProgressAnswered.toFloat() / questionCount
            else -> 0f
        }
}

/** 1 game trong thư viện (Standard: 3 màn; Exam / Practice: 1 màn). */
data class GameCard(
    val gameLocalId: Long,
    val gameMode: String,
    val topic: String?,
    val createdAt: Long,
    val conversationLocalId: Long?,
    /** Loại câu hỏi của game: 1 loại `AppConstants.QuestionType.*` hoặc `MIXED` nếu trộn. */
    val questionType: String,
    val stages: List<StageCard>
) {
    val isCompleted: Boolean get() = stages.isNotEmpty() && stages.all { it.isDone }
    val totalPoints: Double get() = stages.sumOf { it.totalPoints }
    val bestTotal: Double get() = stages.sumOf { it.bestScore ?: 0.0 }
    val doneStages: Int get() = stages.count { it.isDone }
    val rewardedXp: Int get() = stages.sumOf { it.rewardedXp ?: 0 }
}

/** Nội dung 1 màn để làm bài. */
data class QuizContent(
    val game: GameEntity,
    val quiz: QuizEntity,
    val questions: List<QuestionEntity>,
    /** Thứ tự màn trong game (0, 1, 2) và tổng số màn. */
    val stageIndex: Int,
    val stageCount: Int
) {
    /** Có giờ ⇒ chế độ Exam (đáp án hiện sau khi nộp). */
    val isTimed: Boolean get() = quiz.timeLimitMinutes != null
}

/** Lượt làm đang dùng: lượt mới hoặc lượt dở được làm tiếp (kèm câu đã trả lời). */
data class StartedQuiz(
    val attempt: QuizAttemptEntity,
    val answers: List<QuizAnswerEntity>,
    val resumed: Boolean
)

/** Kết quả nộp bài. */
data class SubmitResult(
    val attemptLocalId: Long,
    val score: Double,
    /** XP thực của lượt này; 0 khi chưa chốt, xem xpPending để phân biệt. */
    val xpEarned: Int,
    val xpPending: Boolean = false
)

/** Gom các dòng thống kê (mỗi dòng 1 màn) thành danh sách game, giữ thứ tự truy vấn. */
internal fun List<QuizStatsRow>.toGameCards(): List<GameCard> =
    groupBy { it.gameLocalId }.values.map { rows ->
        val first = rows.first()
        val types = rows.flatMap { it.questionTypes?.split(',').orEmpty() }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        GameCard(
            gameLocalId = first.gameLocalId,
            gameMode = first.gameMode,
            topic = first.topic,
            createdAt = first.gameCreatedAt,
            conversationLocalId = first.conversationLocalId,
            questionType = types.singleOrNull() ?: CreateGameRequestDto.TYPE_MIXED,
            stages = rows.mapIndexed { index, row ->
                StageCard(
                    quizLocalId = row.quizLocalId, index = index, title = row.quizTitle, difficulty = row.difficulty,
                    totalPoints = row.totalPoints, timeLimitMinutes = row.timeLimitMinutes, xpReward = row.xpReward,
                    questionCount = row.questionCount, doneCount = row.doneCount, bestScore = row.bestScore,
                    bestCorrect = row.bestCorrect, lastDoneAttemptLocalId = row.lastDoneAttemptLocalId,
                    rewardedXp = row.rewardedXp, inProgressAttemptLocalId = row.inProgressAttemptLocalId,
                    inProgressAnswered = row.inProgressAnswered
                )
            }
        )
    }
