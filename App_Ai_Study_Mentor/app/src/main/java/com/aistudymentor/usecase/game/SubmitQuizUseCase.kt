package com.aistudymentor.usecase.game

import com.aistudymentor.data.repository.IGameRepository
import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.GameMode
import com.aistudymentor.utils.AppConstants.XpSource
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.DateUtils
import javax.inject.Inject

/**
 * Nộp bài (F27, F33; 06, Mục 5.2, 9.3). Điểm máy chấm là KẾT QUẢ CHÍNH THỨC — server không chấm lại.
 *
 * Luật:
 * - Điểm = tổng `points_earned` các câu đã chấm (câu bỏ trống = 0).
 * - XP lượt ĐẦU của màn: `xp_reward` của màn (STANDARD 20 / 40 / 60, EXAM 50); PRACTICE: 5 × số câu đúng.
 * - XP LÀM LẠI: +2, tối đa 1 lần / màn / ngày (giờ Việt Nam); lần sau trong ngày: 0 XP.
 * - Lượt đã nộp ⇒ trả kết quả cũ (bấm nộp 2 lần không cộng XP 2 lần).
 * - Lưu bài trước, cộng XP sau: lỗi cộng XP không làm mất bài làm.
 */
class SubmitQuizUseCase @Inject constructor(
    private val gameRepository: IGameRepository,
    private val gamificationRepository: IGamificationRepository
) {
    suspend operator fun invoke(attemptLocalId: Long, now: Long = System.currentTimeMillis()): AppResult<SubmitResult> {
        val attempt = gameRepository.getAttempt(attemptLocalId) ?: return notFound()
        if (attempt.status == AppConstants.AttemptStatus.DONE) {
            return AppResult.Success(SubmitResult(attemptLocalId, attempt.score ?: 0.0, attempt.xpEarned ?: 0))
        }
        val quiz = gameRepository.getQuiz(attempt.quizLocalId) ?: return notFound()
        val game = gameRepository.getGame(quiz.gameLocalId) ?: return notFound()

        // Chỉ tính câu trả lời thuộc màn này
        val questionIds = gameRepository.getQuestions(quiz.localId).map { it.localId }.toSet()
        val answers = gameRepository.getAnswers(attemptLocalId).filter { it.questionLocalId in questionIds }
        val score = answers.sumOf { it.pointsEarned }
        val correct = answers.count { it.isCorrect }

        val isFirst = !gameRepository.hasDoneAttempt(quiz.localId, exceptAttemptLocalId = attemptLocalId)
        val (xp, source) = when {
            isFirst && game.gameMode == GameMode.PRACTICE -> AppConstants.Xp.PRACTICE_PER_CORRECT * correct to XpSource.PRACTICE
            isFirst -> quiz.xpReward to XpSource.QUIZ
            gameRepository.countRetakeXpSince(quiz.localId, DateUtils.startOfTodayMillis(now)) == 0 ->
                AppConstants.Xp.RETAKE to XpSource.RETAKE
            else -> 0 to XpSource.RETAKE
        }

        val saved = gameRepository.submitAttempt(attemptLocalId, score, isXpRewarded = isFirst, xpEarned = xp, completedAt = now)
        if (saved is AppResult.Error) return saved

        // D giới hạn retake theo QUIZ/ngày; lượt đầu dùng UID attempt để retry không cộng trùng.
        val sourceRefUid = if (source == XpSource.RETAKE) quiz.uid else attempt.uid
        if (xp > 0) gamificationRepository.addXp(source, sourceRefUid, xp)   // lỗi XP không chặn nộp bài
        return AppResult.Success(SubmitResult(attemptLocalId, score, xp))
    }

    private fun notFound() = AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy lượt làm bài")
}
