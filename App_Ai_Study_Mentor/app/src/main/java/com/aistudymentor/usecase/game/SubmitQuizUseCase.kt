package com.aistudymentor.usecase.game

import com.aistudymentor.data.repository.IGameRepository
import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.GameMode
import com.aistudymentor.utils.AppConstants.XpSource
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

/**
 * Nộp bài (F27, F33; 06, Mục 5.2, 9.3). Điểm máy chấm là KẾT QUẢ CHÍNH THỨC — server không chấm lại.
 *
 * Luật:
 * - Điểm = tổng `points_earned` các câu đã chấm (câu bỏ trống = 0).
 * - XP lượt ĐẦU của màn: `xp_reward` của màn (STANDARD 20 / 40 / 60, EXAM 50); PRACTICE: 5 × số câu đúng.
 * - XP LÀM LẠI: +2, tối đa 1 lần / màn / ngày (giờ Việt Nam); lần sau trong ngày: 0 XP.
 * - "Hoàn thành bài" (F33) cần trả lời ít nhất 1 câu: nộp trắng ⇒ 0 XP và KHÔNG tính là lượt đầu
 *   (`is_xp_rewarded = false`) ⇒ lần làm thật sau đó vẫn nhận đủ XP lượt đầu; không cày XP bằng cách nộp trắng.
 * - Lưu DONE với xpEarned = null trước; dùng settleAttemptXp để ghi XP thực và ledger nguyên tử.
 * - Lỗi XP vẫn trả kết quả bài làm với xpPending = true; gọi lại cùng attempt để thử lại.
 * - Lượt đã chốt XP (kể cả 0) trả kết quả cũ, không cộng lại.
 */
class SubmitQuizUseCase @Inject constructor(
    private val gameRepository: IGameRepository,
    private val gamificationRepository: IGamificationRepository
) {
    suspend operator fun invoke(attemptLocalId: Long, now: Long = System.currentTimeMillis()): AppResult<SubmitResult> {
        try {
            val attempt = gameRepository.getAttempt(attemptLocalId) ?: return notFound()
            if (attempt.status == AppConstants.AttemptStatus.DONE && attempt.xpEarned != null) {
                return AppResult.Success(SubmitResult(attemptLocalId, attempt.score ?: 0.0, attempt.xpEarned))
            }
            val quiz = gameRepository.getQuiz(attempt.quizLocalId) ?: return notFound()
            val game = gameRepository.getGame(quiz.gameLocalId) ?: return notFound()
            val questionIds = gameRepository.getQuestions(quiz.localId).map { it.localId }.toSet()
            val answers = gameRepository.getAnswers(attemptLocalId).filter { it.questionLocalId in questionIds }
            val answered = answers.count { !it.selectedAnswer.isNullOrBlank() }

            val saved = if (attempt.status == AppConstants.AttemptStatus.DONE) attempt else {
                val isFirst = answered > 0 &&
                    !gameRepository.hasRewardedAttempt(quiz.localId, exceptAttemptLocalId = attemptLocalId)
                when (val result = gameRepository.submitAttempt(
                    attemptLocalId, answers.sumOf { it.pointsEarned }, isXpRewarded = isFirst,
                    xpEarned = null, completedAt = now
                )) {
                    is AppResult.Error -> return result
                    is AppResult.Success -> result.data
                }
            }
            // Một caller khác có thể đã nộp/chốt trong lúc chờ; dùng snapshot repository trả về.
            saved.xpEarned?.let {
                return AppResult.Success(SubmitResult(saved.localId, saved.score ?: 0.0, it))
            }
            val (requestedXp, source) = when {
                saved.isXpRewarded && game.gameMode == GameMode.PRACTICE ->
                    AppConstants.Xp.PRACTICE_PER_CORRECT * answers.count { it.isCorrect } to XpSource.PRACTICE
                saved.isXpRewarded -> quiz.xpReward to XpSource.QUIZ
                answered == 0 -> 0 to XpSource.RETAKE   // nộp trắng: chốt 0 XP, không ăn suất +2 làm lại
                else -> AppConstants.Xp.RETAKE to XpSource.RETAKE
            }
            // Repository chốt ledger và xp_earned cùng transaction; không ghi XP dự kiến.
            return when (val result = gamificationRepository.settleAttemptXp(saved.localId, source, requestedXp)) {
                is AppResult.Success -> AppResult.Success(SubmitResult(saved.localId, saved.score ?: 0.0, result.data))
                is AppResult.Error -> AppResult.Success(SubmitResult(saved.localId, saved.score ?: 0.0, 0, xpPending = true))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Chưa xử lý được bài làm. Vui lòng thử lại.")
        }
    }

    private fun notFound() = AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy lượt làm bài")
}
