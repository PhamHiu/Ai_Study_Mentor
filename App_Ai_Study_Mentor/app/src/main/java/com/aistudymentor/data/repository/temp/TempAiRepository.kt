package com.aistudymentor.data.repository.temp

import com.aistudymentor.data.remote.dto.game.AiQuestionDto
import com.aistudymentor.data.remote.dto.game.CreateGameRequestDto
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.utils.AppConstants.Difficulty
import com.aistudymentor.utils.AppConstants.QuestionType
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.delay
import javax.inject.Inject

/**
 * ⚠ BẢN TẠM của C — sinh câu hỏi MẪU ngay trên máy, KHÔNG gọi AI, để làm & thử phần Game khi B chưa xong.
 * Gắn ở khối C của `di/RepositoryModule.kt`.
 *
 * XÓA file này + dòng `@Binds` tạm khi B có `AiRepositoryImpl` thật.
 */
class TempAiRepository @Inject constructor() : IAiRepository {

    override suspend fun generateQuestions(
        feature: String,
        topic: String,
        questionType: String,
        difficulty: String,
        count: Int,
        context: String?
    ): AppResult<List<AiQuestionDto>> {
        delay(600)   // giả lập thời gian chờ AI để thấy trạng thái Loading
        val questions = (1..count).map { n ->
            val type = if (questionType == CreateGameRequestDto.TYPE_MIXED) TYPES[(n - 1) % TYPES.size] else questionType
            val level = if (difficulty == Difficulty.MIXED) LEVELS[(n - 1) % LEVELS.size] else difficulty
            sample(n, topic, type, level)
        }
        return AppResult.Success(questions)
    }

    private fun sample(n: Int, topic: String, type: String, level: String): AiQuestionDto = when (type) {
        QuestionType.MULTIPLE_CHOICE -> {
            val correctIndex = (n - 1) % 4
            val options = MutableList(4) { "Phương án sai ${it + 1}" }.also { it[correctIndex] = "Phương án đúng" }
            AiQuestionDto(
                questionText = "Câu mẫu $n ($topic): chọn \"Phương án đúng\".",
                questionType = type, options = options, correctAnswer = "ABCD"[correctIndex].toString(),
                explanation = "Câu hỏi mẫu — chưa có AI thật.", difficulty = level
            )
        }
        QuestionType.FILL_BLANK -> AiQuestionDto(
            questionText = "Câu mẫu $n: điền số còn thiếu — $n + $n = ____",
            questionType = type, correctAnswer = "${n * 2}",
            explanation = "$n + $n = ${n * 2}. Câu hỏi mẫu — chưa có AI thật.", difficulty = level
        )
        else -> AiQuestionDto(
            questionText = "Câu mẫu $n: viết lại chủ đề của bài (\"$topic\").",
            questionType = QuestionType.SHORT_ANSWER, correctAnswer = topic,
            explanation = "Câu hỏi mẫu — chưa có AI thật.", difficulty = level
        )
    }

    private companion object {
        val TYPES = listOf(QuestionType.MULTIPLE_CHOICE, QuestionType.FILL_BLANK, QuestionType.SHORT_ANSWER)
        val LEVELS = listOf(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD)
    }
}
