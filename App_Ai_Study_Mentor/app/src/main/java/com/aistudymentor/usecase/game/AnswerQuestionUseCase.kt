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
 * Trả lời lại cùng câu (Exam cho sửa) ⇒ thay câu cũ.
 */
class AnswerQuestionUseCase @Inject constructor(
    private val gameRepository: IGameRepository
) {
    suspend operator fun invoke(attemptLocalId: Long, question: QuestionEntity, answer: String): AppResult<QuizGrader.Grade> {
        val text = answer.trim()
        if (text.isEmpty()) return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Bạn chưa nhập câu trả lời")
        val attempt = gameRepository.getAttempt(attemptLocalId)
            ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy lượt làm bài")
        if (attempt.status == AppConstants.AttemptStatus.DONE) {
            return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Bài đã nộp, không sửa được câu trả lời")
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
}
