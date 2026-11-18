package com.aistudymentor.usecase.game

import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.data.repository.IGameRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.QuizGrader
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

/**
 * Trả lời 1 câu (F27): chấm NGAY TRÊN MÁY bằng [QuizGrader] rồi lưu câu trả lời vào Room.
 * Trả kết quả chấm để màn hình hiện đúng / sai + giải thích (Standard, Practice) hoặc giữ kín tới khi nộp (Exam).
 *
 * Luật được giữ ở đây (không chỉ ở màn hình) vì điểm máy chấm là kết quả chính thức (OD-14):
 * - Câu phải thuộc màn của lượt làm; lượt đã nộp ⇒ không sửa.
 * - Bài KHÔNG giờ (Standard, Practice): đáp án hiện ngay sau khi trả lời ⇒ mỗi câu chỉ trả lời 1 lần.
 * - Bài CÓ giờ (Exam): sửa được tới khi nộp, nhưng quá giờ ([GameRules.EXAM_GRACE_MILLIS] cho độ trễ lưu) ⇒ từ chối.
 */
class AnswerQuestionUseCase @Inject constructor(
    private val gameRepository: IGameRepository
) {
    suspend operator fun invoke(
        attemptLocalId: Long,
        question: QuestionEntity,
        answer: String,
        now: Long = System.currentTimeMillis()
    ): AppResult<QuizGrader.Grade> {
        val text = answer.trim()
        if (text.isEmpty()) return invalid("Bạn chưa nhập câu trả lời")
        val attempt = gameRepository.getAttempt(attemptLocalId)
            ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy lượt làm bài")
        if (attempt.status == AppConstants.AttemptStatus.DONE) return invalid("Bài đã nộp, không sửa được câu trả lời")
        if (question.quizLocalId != attempt.quizLocalId) return invalid("Câu hỏi không thuộc bài đang làm")

        val quiz = gameRepository.getQuiz(attempt.quizLocalId)
            ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy bài làm")
        val limitMinutes = quiz.timeLimitMinutes
        if (limitMinutes != null) {
            val deadline = attempt.startedAt + limitMinutes * 60_000L + GameRules.EXAM_GRACE_MILLIS
            if (now > deadline) return invalid(MSG_TIME_UP)
        } else {
            val alreadyAnswered = gameRepository.getAnswers(attemptLocalId)
                .any { it.questionLocalId == question.localId && !it.selectedAnswer.isNullOrBlank() }
            if (alreadyAnswered) return invalid("Câu này đã được chấm, hãy sang câu tiếp theo")
        }

        val grade = QuizGrader.grade(question, text)
        return try {
            gameRepository.saveAnswer(
                QuizAnswerEntity(
                    attemptLocalId = attemptLocalId,
                    questionLocalId = question.localId,
                    selectedAnswer = text,
                    isCorrect = grade.isCorrect,
                    pointsEarned = grade.pointsEarned
                )
            )
            AppResult.Success(grade)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Không lưu được câu trả lời, vui lòng thử lại")
        }
    }

    private fun invalid(message: String) = AppResult.Error(AppConstants.ErrorCode.VALIDATION, message)

    companion object {
        const val MSG_TIME_UP = "Đã hết giờ làm bài, câu trả lời không được lưu"
    }
}
