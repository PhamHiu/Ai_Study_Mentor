package com.aistudymentor.usecase.game

import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.remote.dto.game.AiQuestionDto
import com.aistudymentor.data.remote.dto.game.CreateGameRequestDto
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.Difficulty
import com.aistudymentor.utils.AppConstants.QuestionType
import com.aistudymentor.utils.QuizGrader
import kotlin.random.Random

/**
 * Luật dựng game dùng chung cho các UseCase nhóm Game (06, Mục 5.2; prototype "Popup tạo trò chơi"). Chủ: C.
 * Hàm thuần — không gọi Repository.
 */
internal object GameRules {

    /** STANDARD: 3 màn Dễ → Khó, mỗi màn 10 câu. */
    val STANDARD_STAGES = listOf(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD)
    const val STANDARD_QUESTIONS_PER_STAGE = 10

    const val TOPIC_MAX_LENGTH = 100

    /**
     * Số câu hợp lệ tối thiểu AI phải trả để màn / bài được lưu: một nửa số câu yêu cầu (làm tròn lên), ít nhất 1.
     * Ít hơn ⇒ chủ đề không đủ để tạo game (vd chủ đề vô nghĩa lọt qua bộ lọc chữ) ⇒ báo lỗi, không lưu game thiếu câu.
     */
    fun minQuestions(requested: Int): Int = ((requested + 1) / 2).coerceAtLeast(1)
    const val EXAM_MAX_MINUTES = 120

    /** Exam: cho phép lưu câu trả lời trễ tối đa chừng này sau hạn giờ (độ trễ lưu / chuyển màn), quá ⇒ từ chối. */
    const val EXAM_GRACE_MILLIS = 5_000L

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
     *
     * Bỏ câu không đúng mẫu AI được yêu cầu (`AiPrompts`; 06, Mục 9.3) — thà thiếu câu còn hơn chấm sai:
     * - thiếu đề / thiếu đáp án, hoặc loại câu nằm ngoài [allowedTypes] (Standard: đúng 1 loại người dùng chọn);
     * - trắc nghiệm: phải đủ 4 lựa chọn KHÁC NHAU (kể cả khác về giá trị số: không có `12/10` và `6/5` cùng lúc),
     *   đáp án đúng chỉ được trỏ vào 1 lựa chọn;
     * - điền chỗ trống: đề phải có chỗ trống `____`;
     * - đề trùng nội dung với câu trước trong cùng màn.
     *
     * Trắc nghiệm được TRỘN thứ tự 4 lựa chọn ([random]) ⇒ đáp án đúng không dồn vào 1 chữ cái
     * (AI hay đặt đáp án ở A, hoặc bị người dùng "dặn" qua ô chủ đề), người học không đoán được theo vị trí.
     *
     * @param fixedDifficulty có giá trị ⇒ mọi câu dùng độ khó này (màn STANDARD, Practice);
     *                        `null` ⇒ dùng độ khó AI gán từng câu (Exam trộn).
     */
    fun toQuestions(
        items: List<AiQuestionDto>,
        fixedDifficulty: String?,
        allowedTypes: List<String> = SINGLE_TYPES,
        random: Random = Random.Default
    ): List<QuestionEntity> {
        val seen = HashSet<String>()
        return items.mapNotNull { toQuestion(it, fixedDifficulty, allowedTypes, random) }
            .filter { seen.add(QuizGrader.normalize(it.questionText)) }
            .mapIndexed { index, question -> question.copy(position = index + 1) }
    }

    /** Loại câu được phép theo lựa chọn ở popup: 1 loại cụ thể, hoặc "Trộn" (Exam) ⇒ cả 3 loại. */
    fun allowedTypesFor(selected: String): List<String> =
        if (selected == CreateGameRequestDto.TYPE_MIXED) SINGLE_TYPES else listOf(selected)

    /**
     * Exam: AI trả ít câu hơn số câu yêu cầu ⇒ thu thời gian theo tỉ lệ (làm tròn lên, ít nhất 1 phút),
     * để thời gian / câu vẫn đúng như người dùng đã chọn.
     */
    fun scaledMinutes(minutes: Int, requestedCount: Int, actualCount: Int): Int {
        if (requestedCount <= 0 || actualCount >= requestedCount) return minutes
        return ((minutes.toLong() * actualCount + requestedCount - 1) / requestedCount).toInt().coerceAtLeast(1)
    }

    private fun toQuestion(item: AiQuestionDto, fixedDifficulty: String?, allowedTypes: List<String>, random: Random): QuestionEntity? {
        val text = item.questionText.trim()
        val type = item.questionType.trim().uppercase()
        if (text.isEmpty() || type !in SINGLE_TYPES || type !in allowedTypes) return null
        val difficulty = fixedDifficulty
            ?: item.difficulty.trim().uppercase().takeIf { it in SINGLE_DIFFICULTIES }
            ?: Difficulty.MEDIUM

        var options: List<String> = emptyList()
        val correct: String
        if (type == QuestionType.MULTIPLE_CHOICE) {
            val raw = item.options.map { it.trim() }.filter { it.isNotEmpty() }
            if (raw.size < OPTION_COUNT) return null
            val four = raw.take(OPTION_COUNT)
            // 2 lựa chọn giống nhau / cùng giá trị (12/10 và 6/5) ⇒ người chọn lựa chọn "kia" bị chấm sai dù đúng
            if (hasEquivalentOptions(four)) return null
            val correctIndex = correctIndex(item.correctAnswer, four) ?: return null
            val order = four.indices.shuffled(random)
            options = order.map { four[it] }
            correct = LETTERS[order.indexOf(correctIndex)]
        } else {
            correct = item.correctAnswer.trim()
            if (correct.isEmpty()) return null
            if (type == QuestionType.FILL_BLANK && !BLANK.containsMatchIn(text)) return null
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

    /**
     * Luyện tập từ Chat (lưu qua `savePracticeFromChat`, mở bằng màn Game): màn Game chấm trắc nghiệm theo chữ cái
     * ⇒ quy `correctAnswer` về `A`–`D`. Câu trắc nghiệm thiếu / trùng lựa chọn hoặc không xác định được đáp án ⇒ bỏ.
     * Câu dạng khác giữ nguyên. Thứ tự lựa chọn giữ nguyên (không trộn).
     */
    fun normalizeChoiceAnswers(items: List<AiQuestionDto>): List<AiQuestionDto> = items.mapNotNull { item ->
        val type = item.questionType.trim().uppercase().ifEmpty { QuestionType.MULTIPLE_CHOICE }
        if (type != QuestionType.MULTIPLE_CHOICE) return@mapNotNull item
        val four = item.options.map { it.trim() }.filter { it.isNotEmpty() }.take(OPTION_COUNT)
        if (four.size < OPTION_COUNT || hasEquivalentOptions(four)) return@mapNotNull null
        val index = correctIndex(item.correctAnswer, four) ?: return@mapNotNull null
        item.copy(questionType = type, options = four, correctAnswer = LETTERS[index])
    }

    /**
     * Có 2 lựa chọn trùng nhau: giống chữ sau [QuizGrader.normalize], hoặc cùng giá trị số
     * (`12/10` – `6/5`, `1/2` – `0,5` – `50%`).
     */
    fun hasEquivalentOptions(options: List<String>): Boolean {
        if (options.map { QuizGrader.normalize(it) }.toSet().size < options.size) return true
        for (i in options.indices) for (j in i + 1 until options.size) {
            if (QuizGrader.sameValue(options[i], options[j])) return true
        }
        return false
    }

    /**
     * Vị trí lựa chọn đúng trong [options]. Nhận: chữ cái (`B`), chữ cái kèm dấu (`B.` `B)` `Đáp án B`),
     * hoặc nguyên nội dung lựa chọn. Khớp nhiều hơn 1 lựa chọn / không khớp ⇒ `null` (bỏ câu).
     */
    private fun correctIndex(rawAnswer: String, options: List<String>): Int? {
        val raw = rawAnswer.trim()
        LETTER_ANSWER.matchEntire(raw)?.let { return LETTERS.indexOf(it.groupValues[1].uppercase()) }
        val wanted = QuizGrader.normalize(raw)
        if (wanted.isEmpty()) return null
        val matches = options.indices.filter { QuizGrader.normalize(options[it]) == wanted }
        return matches.singleOrNull()
    }

    private const val OPTION_COUNT = 4
    private val BLANK = Regex("_{2,}|…{2,}|\\.{4,}")
    private val LETTER_ANSWER = Regex("""(?iu)^(?:(?:đáp án|dap an|phương án|phuong an|answer)\s*:?\s*)?([A-D])(?:\s*[.):\-].*)?$""")

    private val LETTERS = listOf("A", "B", "C", "D")
}
