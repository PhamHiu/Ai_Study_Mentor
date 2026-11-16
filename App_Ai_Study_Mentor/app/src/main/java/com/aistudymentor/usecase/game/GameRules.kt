package com.aistudymentor.usecase.game

import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.remote.dto.game.AiQuestionDto
import com.aistudymentor.data.remote.dto.game.CreateGameRequestDto
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.Difficulty
import com.aistudymentor.utils.AppConstants.QuestionType

/**
 * Luật dựng game dùng chung cho các UseCase nhóm Game (06, Mục 5.2; prototype "Popup tạo trò chơi"). Chủ: C.
 * Hàm thuần — không gọi Repository.
 */
internal object GameRules {

    /** STANDARD: 3 màn Dễ → Khó, mỗi màn 10 câu. */
    val STANDARD_STAGES = listOf(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD)
    const val STANDARD_QUESTIONS_PER_STAGE = 10

    const val TOPIC_MAX_LENGTH = 100
    const val EXAM_MAX_MINUTES = 120

    val SINGLE_TYPES = listOf(QuestionType.MULTIPLE_CHOICE, QuestionType.FILL_BLANK, QuestionType.SHORT_ANSWER)
    val EXAM_TYPES = SINGLE_TYPES + CreateGameRequestDto.TYPE_MIXED
    val SINGLE_DIFFICULTIES = listOf(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD)

    /** Điểm mỗi câu theo độ khó: Dễ 10 · Trung bình 20 · Khó 30. */
    fun pointsFor(difficulty: String): Double = when (difficulty) {
        Difficulty.HARD -> 30.0
        Difficulty.MEDIUM -> 20.0
        else -> 10.0
    }

    /** XP hoàn thành màn theo cấu hình `xp.stage_reward` = [màn 1, màn 2, màn 3, Exam]; thiếu ⇒ mặc định. */
    fun stageReward(rewards: List<Int>, index: Int): Int =
        rewards.getOrNull(index) ?: AppConstants.Defaults.STAGE_REWARD.getOrElse(index) { 0 }

    /**
     * Đổi câu hỏi AI ⇒ [QuestionEntity] (chưa có `quizLocalId`, Repository điền khi lưu).
     * Bỏ câu sai cấu trúc (thiếu đề, thiếu đáp án, trắc nghiệm không đủ lựa chọn / đáp án ngoài A–D).
     *
     * @param fixedDifficulty có giá trị ⇒ mọi câu dùng độ khó này (màn STANDARD, Practice);
     *                        `null` ⇒ dùng độ khó AI gán từng câu (Exam trộn).
     */
    fun toQuestions(items: List<AiQuestionDto>, fixedDifficulty: String?): List<QuestionEntity> =
        items.mapNotNull { toQuestion(it, fixedDifficulty) }
            .mapIndexed { index, question -> question.copy(position = index + 1) }

    private fun toQuestion(item: AiQuestionDto, fixedDifficulty: String?): QuestionEntity? {
        val text = item.questionText.trim()
        val type = item.questionType.trim().uppercase()
        if (text.isEmpty() || type !in SINGLE_TYPES) return null
        val difficulty = fixedDifficulty
            ?: item.difficulty.trim().uppercase().takeIf { it in SINGLE_DIFFICULTIES }
            ?: Difficulty.MEDIUM

        var options: List<String> = emptyList()
        val correct: String
        if (type == QuestionType.MULTIPLE_CHOICE) {
            options = item.options.map { it.trim() }.filter { it.isNotEmpty() }.take(4)
            if (options.size < 2) return null
            val raw = item.correctAnswer.trim()
            val letterIndex = LETTERS.indexOf(raw.uppercase())
            // AI có thể trả nội dung lựa chọn thay vì chữ cái ⇒ đổi về chữ cái
            val index = if (letterIndex >= 0) letterIndex else options.indexOfFirst { it.equals(raw, ignoreCase = true) }
            if (index !in options.indices) return null
            correct = LETTERS[index]
        } else {
            correct = item.correctAnswer.trim()
            if (correct.isEmpty()) return null
        }

        return QuestionEntity(
            quizLocalId = 0,
            questionText = text,
            questionType = type,
            optionA = options.getOrNull(0), optionB = options.getOrNull(1),
            optionC = options.getOrNull(2), optionD = options.getOrNull(3),
            correctAnswer = correct,
            acceptedAnswers = item.acceptedAnswers.map { it.trim() }.filter { it.isNotEmpty() },
            explanation = item.explanation?.trim()?.takeIf { it.isNotEmpty() },
            difficultyQuestions = difficulty,
            points = pointsFor(difficulty),
            position = 0
        )
    }

    private val LETTERS = listOf("A", "B", "C", "D")
}
