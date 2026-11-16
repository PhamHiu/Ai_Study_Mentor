package com.aistudymentor.usecase.game

import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.entity.QuizEntity
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.data.repository.IConfigRepository
import com.aistudymentor.data.repository.IGameRepository
import com.aistudymentor.data.repository.NewStage
import com.aistudymentor.data.repository.SavedGame
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.ConfigKey
import com.aistudymentor.utils.AppConstants.GameMode
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/**
 * Tạo bộ Luyện tập (PRACTICE) từ 1 hội thoại — nút "Luyện tập thêm" trong Chat (F21, F23–F26; 06, Mục 5.2; prototype).
 * B gọi UseCase này từ `PracticeSetupDialog` của màn Chat; xong thì mở thẳng màn làm bài (`SavedGame.quizLocalIds[0]`).
 *
 * Luật: độ khó Dễ / Trung bình / Khó (10 / 20 / 30 điểm mỗi câu) · 1 loại câu hỏi · 1 – `game.max_questions` câu ·
 * 1 màn không giờ · XP tính khi nộp (5 × số câu đúng ở lần đầu). Dùng tiêu đề + tóm tắt hội thoại làm chủ đề / ngữ cảnh cho AI.
 *
 * Ghi chú: đọc hội thoại qua `IGameRepository.getPracticeSource()` (chỉ ĐỌC bảng của B) thay vì `IChatRepository`
 * để không phải chờ B — B có thể đổi sang `IChatRepository` sau nếu muốn.
 */
class CreatePracticeFromChatUseCase @Inject constructor(
    private val gameRepository: IGameRepository,
    private val aiRepository: IAiRepository,
    private val configRepository: IConfigRepository
) {
    suspend operator fun invoke(
        conversationLocalId: Long,
        difficulty: String,
        questionType: String,
        count: Int
    ): AppResult<SavedGame> {
        if (difficulty !in GameRules.SINGLE_DIFFICULTIES) return invalid("Độ khó không hợp lệ")
        if (questionType !in GameRules.SINGLE_TYPES) return invalid("Loại câu hỏi không hợp lệ")
        val maxQuestions = configRepository.getInt(ConfigKey.GAME_MAX_QUESTIONS)
        if (count !in 1..maxQuestions) return invalid("Số câu từ 1 đến $maxQuestions")

        val source = gameRepository.getPracticeSource(conversationLocalId)
            ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy hội thoại")
        val topic = source.title?.trim()?.takeIf { it.isNotEmpty() }
            ?: source.summary?.trim()?.take(GameRules.TOPIC_MAX_LENGTH)?.takeIf { it.isNotEmpty() }
            ?: "Luyện tập"

        val generated = aiRepository.generateQuestions(
            feature = AppConstants.AiFeature.PRACTICE, topic = topic, questionType = questionType,
            difficulty = difficulty, count = count, context = source.summary
        )
        val questions = when (generated) {
            is AppResult.Error -> return generated
            is AppResult.Success -> GameRules.toQuestions(generated.data, fixedDifficulty = difficulty, allowedTypes = listOf(questionType))
        }
        if (questions.isEmpty()) {
            return AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, "AI chưa tạo được câu hỏi, vui lòng thử lại")
        }

        val now = System.currentTimeMillis()
        val game = GameEntity(
            gameMode = GameMode.PRACTICE, topic = topic.take(GameRules.TOPIC_MAX_LENGTH),
            conversationLocalId = conversationLocalId, createdAt = now
        )
        val stage = NewStage(
            quiz = QuizEntity(
                gameLocalId = 0, title = "Practice", totalPoints = questions.sumOf { it.points },
                difficultyQuizzes = difficulty, xpReward = 0, createdAt = now   // XP Practice tính theo số câu đúng
            ),
            questions = questions
        )
        return gameRepository.saveBundle(game, listOf(stage))
    }

    private fun invalid(message: String) = AppResult.Error(AppConstants.ErrorCode.VALIDATION, message)
}
