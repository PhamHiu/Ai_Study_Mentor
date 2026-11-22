package com.aistudymentor.usecase.game

import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.entity.QuizEntity
import com.aistudymentor.data.remote.dto.game.CreateGameRequestDto
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.data.repository.IConfigRepository
import com.aistudymentor.data.repository.IGameRepository
import com.aistudymentor.data.repository.NewStage
import com.aistudymentor.data.repository.SavedGame
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.ConfigKey
import com.aistudymentor.utils.AppConstants.Difficulty
import com.aistudymentor.utils.AppConstants.GameMode
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.TopicValidator
import javax.inject.Inject

/**
 * Tạo game STANDARD / EXAM từ popup "Tạo trò chơi mới" (F21, F22; 06, Mục 5.2, 9.3; prototype). Cần mạng (gọi AI).
 *
 * Luật:
 * - Chủ đề bắt buộc, tối đa 100 ký tự, phải có nghĩa ([TopicValidator] chặn chuỗi gõ bừa TRƯỚC khi gọi AI ⇒ không tốn lượt).
 * - AI trả quá ít câu hợp lệ (dưới một nửa số câu yêu cầu) ⇒ coi như chủ đề không tạo được game, không lưu gì.
 * - Câu sai mẫu (sai loại đã chọn, trắc nghiệm thiếu / trùng lựa chọn, điền chỗ trống không có `____`) bị bỏ;
 *   thứ tự lựa chọn trắc nghiệm được trộn ([GameRules.toQuestions]). Exam thiếu câu ⇒ thời gian thu theo tỉ lệ.
 * - STANDARD: 3 màn Dễ → Trung bình → Khó × 10 câu; 10 / 20 / 30 điểm mỗi câu; XP màn = `xp.stage_reward` (20 / 40 / 60);
 *   1 loại câu hỏi cho cả game.
 * - EXAM: 1 màn có giờ, 1 – `game.max_questions` câu (mặc định 20), độ khó AI trộn, điểm theo độ khó từng câu,
 *   thời gian mặc định = số câu × `game.exam_minutes_per_question`; loại câu được chọn "Trộn"; XP = `xp.stage_reward[3]` (50).
 * - STANDARD: AI sinh câu hỏi cả 3 màn SONG SONG, 1 lượt cho cả game; lỗi ở màn nào ⇒ dừng, không lưu gì, không trừ lượt.
 *   Xong hết ⇒ lưu trọn gói (Room + Outbox `game`).
 */
class CreateGameUseCase @Inject constructor(
    private val gameRepository: IGameRepository,
    private val aiRepository: IAiRepository,
    private val configRepository: IConfigRepository
) {
    suspend operator fun invoke(request: CreateGameRequestDto): AppResult<SavedGame> {
        val topic = request.topic.trim()
        if (topic.isEmpty()) return invalid("Vui lòng nhập chủ đề")
        if (topic.length > GameRules.TOPIC_MAX_LENGTH) return invalid("Chủ đề tối đa ${GameRules.TOPIC_MAX_LENGTH} ký tự")
        TopicValidator.check(topic)?.let { return invalid(it) }

        val rewards = configRepository.getIntList(ConfigKey.XP_STAGE_REWARD)
        val now = System.currentTimeMillis()

        val stages = when (request.gameMode) {
            GameMode.STANDARD -> buildStandard(topic, request.questionType, rewards, now)
            GameMode.EXAM -> buildExam(topic, request, rewards, now)
            else -> return invalid("Kiểu trò chơi không hợp lệ")
        }
        val stageList = when (stages) {
            is AppResult.Error -> return stages
            is AppResult.Success -> stages.data
        }

        val game = GameEntity(gameMode = request.gameMode, topic = topic, createdAt = now)
        return gameRepository.saveBundle(game, stageList)
    }

    private suspend fun buildStandard(topic: String, type: String, rewards: List<Int>, now: Long): AppResult<List<NewStage>> {
        if (type !in GameRules.SINGLE_TYPES) return invalid("Loại câu hỏi không hợp lệ")
        // 3 màn sinh SONG SONG trong 1 lần gọi (1 lượt cho cả game) — trước đây nối tiếp từng màn, mỗi màn 1 lượt
        val sets = when (val generated = aiRepository.generateQuestionSets(
            topic = topic, questionType = type,
            difficulties = GameRules.STANDARD_STAGES, countEach = GameRules.STANDARD_QUESTIONS_PER_STAGE
        )) {
            is AppResult.Error -> return friendly(generated)
            is AppResult.Success -> generated.data
        }
        val stages = GameRules.STANDARD_STAGES.mapIndexed { index, difficulty ->
            val questions = GameRules.toQuestions(sets[difficulty].orEmpty(), fixedDifficulty = difficulty, allowedTypes = listOf(type))
            if (questions.size < GameRules.minQuestions(GameRules.STANDARD_QUESTIONS_PER_STAGE)) return aiFailed()
            NewStage(
                quiz = QuizEntity(
                    gameLocalId = 0, title = "$topic — Màn ${index + 1}", totalPoints = questions.sumOf { it.points },
                    difficultyQuizzes = difficulty, xpReward = GameRules.stageReward(rewards, index), createdAt = now
                ),
                questions = questions
            )
        }
        return AppResult.Success(stages)
    }

    private suspend fun buildExam(topic: String, request: CreateGameRequestDto, rewards: List<Int>, now: Long): AppResult<List<NewStage>> {
        if (request.questionType !in GameRules.EXAM_TYPES) return invalid("Loại câu hỏi không hợp lệ")
        val maxQuestions = configRepository.getInt(ConfigKey.GAME_MAX_QUESTIONS)
        val count = request.questionCount ?: maxQuestions
        if (count !in 1..maxQuestions) return invalid("Số câu từ 1 đến $maxQuestions")
        val minutesPerQuestion = configRepository.getInt(ConfigKey.GAME_EXAM_MINUTES_PER_QUESTION)
        val minutes = request.timeLimitMinutes ?: (count * minutesPerQuestion)
        if (minutes !in 1..GameRules.EXAM_MAX_MINUTES) return invalid("Thời gian từ 1 đến ${GameRules.EXAM_MAX_MINUTES} phút")

        val generated = aiRepository.generateQuestions(
            feature = AppConstants.AiFeature.GAME, topic = topic, questionType = request.questionType,
            difficulty = Difficulty.MIXED, count = count
        )
        val questions = when (generated) {
            is AppResult.Error -> return friendly(generated)
            is AppResult.Success -> GameRules.toQuestions(
                generated.data, fixedDifficulty = null, allowedTypes = GameRules.allowedTypesFor(request.questionType)
            )
        }
        if (questions.size < GameRules.minQuestions(count)) return aiFailed()
        return AppResult.Success(
            listOf(
                NewStage(
                    quiz = QuizEntity(
                        gameLocalId = 0, title = "Exam", totalPoints = questions.sumOf { it.points },
                        timeLimitMinutes = GameRules.scaledMinutes(minutes, count, questions.size),
                        difficultyQuizzes = Difficulty.MIXED,
                        xpReward = GameRules.stageReward(rewards, EXAM_REWARD_INDEX), createdAt = now
                    ),
                    questions = questions
                )
            )
        )
    }

    private fun invalid(message: String) = AppResult.Error(AppConstants.ErrorCode.VALIDATION, message)
    private fun aiFailed() = AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, AI_FAILED_MESSAGE)

    /**
     * Lỗi "AI không dùng được" từ tầng AI mang chi tiết kỹ thuật (tên nhà cung cấp, "sai cấu trúc"…) ⇒ đổi thành câu
     * người dùng hiểu và làm theo được. Lỗi khác (hết lượt, mất mạng, nội dung không phù hợp) giữ nguyên.
     */
    private fun friendly(error: AppResult.Error): AppResult.Error =
        if (error.code == AppConstants.ErrorCode.AI_UNAVAILABLE) aiFailed() else error

    private companion object {
        /** Vị trí XP của Exam trong `xp.stage_reward` = [màn 1, màn 2, màn 3, Exam]. */
        const val EXAM_REWARD_INDEX = 3
        const val AI_FAILED_MESSAGE =
            "AI chưa tạo được câu hỏi cho chủ đề này. Hãy thử lại hoặc nhập chủ đề cụ thể hơn (tên bài học, chương, kiến thức)."
    }
}
