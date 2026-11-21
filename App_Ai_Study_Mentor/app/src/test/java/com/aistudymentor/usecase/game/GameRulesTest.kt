package com.aistudymentor.usecase.game

import com.aistudymentor.data.remote.dto.game.AiQuestionDto
import com.aistudymentor.data.remote.dto.game.CreateGameRequestDto
import com.aistudymentor.utils.AppConstants.Difficulty
import com.aistudymentor.utils.AppConstants.QuestionType
import com.aistudymentor.utils.QuizGrader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Luật nhận câu hỏi AI trả về: bỏ câu sai mẫu, trộn thứ tự lựa chọn mà vẫn giữ đúng đáp án. */
class GameRulesTest {

    private fun choice(options: List<String>, correct: String, text: String = "Thủ đô của Pháp?") = AiQuestionDto(
        questionText = text, questionType = QuestionType.MULTIPLE_CHOICE, options = options,
        correctAnswer = correct, difficulty = Difficulty.EASY
    )

    private fun fill(text: String) = AiQuestionDto(
        questionText = text, questionType = QuestionType.FILL_BLANK, correctAnswer = "Hà Nội", difficulty = Difficulty.EASY
    )

    private val paris = listOf("Paris", "Lyon", "Nice", "Lille")

    @Test fun `tron lua chon nhung dap an dung van tro vao Paris`() {
        repeat(20) { seed ->
            val q = GameRules.toQuestions(listOf(choice(paris, "A")), Difficulty.EASY, random = Random(seed)).single()
            val options = listOf(q.optionA, q.optionB, q.optionC, q.optionD)
            assertEquals("Paris", options["ABCD".indexOf(q.correctAnswer)])
            assertTrue(QuizGrader.isCorrect(q, q.correctAnswer))
        }
    }

    @Test fun `dap an dung khong don vao 1 chu cai`() {
        val letters = (0 until 40).map { seed ->
            GameRules.toQuestions(listOf(choice(paris, "A")), Difficulty.EASY, random = Random(seed)).single().correctAnswer
        }.toSet()
        assertTrue(letters.size >= 3)
    }

    @Test fun `nhan dap an dang chu cai kem dau hoac noi dung`() {
        listOf("A", "a", "A.", "A) Paris", "Đáp án A", "Đáp án: A", "Paris", " paris ").forEach { answer ->
            val q = GameRules.toQuestions(listOf(choice(paris, answer)), Difficulty.EASY).singleOrNull()
            assertTrue("phải nhận: $answer", q != null)
        }
    }

    @Test fun `bo trac nghiem thieu lua chon, trung lua chon, dap an khong ro`() {
        val bad = listOf(
            choice(listOf("Paris", "Lyon", "Nice"), "A"),                    // thiếu lựa chọn
            choice(listOf("Paris", "paris", "Nice", "Lille"), "A"),          // 2 lựa chọn giống nhau
            choice(paris, "E"),                                              // chữ cái ngoài A–D
            choice(paris, "Marseille")                                       // không khớp lựa chọn nào
        )
        assertEquals(0, GameRules.toQuestions(bad, Difficulty.EASY).size)
    }

    @Test fun `bo trac nghiem co 2 lua chon cung gia tri`() {
        val sum = "Tính 6/10 + 6/10 = ?"
        val bad = listOf(
            choice(listOf("12/10", "6/20", "36/10", "6/5"), "A", text = sum),             // 12/10 = 6/5
            choice(listOf("1/2", "0,5", "1/3", "1/4"), "A", text = "Một nửa bằng?"),      // 1/2 = 0,5
            choice(listOf("50%", "0.5", "25%", "75%"), "A", text = "Một nửa là bao nhiêu phần trăm?")
        )
        assertEquals(0, GameRules.toQuestions(bad, Difficulty.EASY).size)

        val good = choice(listOf("12/10", "6/20", "36/10", "12/20"), "A", text = sum)
        assertEquals(1, GameRules.toQuestions(listOf(good), Difficulty.EASY).size)
    }

    @Test fun `hasEquivalentOptions`() {
        assertTrue(GameRules.hasEquivalentOptions(listOf("12/10", "6/20", "36/10", "6/5")))
        assertTrue(GameRules.hasEquivalentOptions(listOf("Paris", "paris", "Nice", "Lille")))
        assertFalse(GameRules.hasEquivalentOptions(paris))
        assertFalse(GameRules.hasEquivalentOptions(listOf("12/10", "6/20", "36/10", "12/20")))
    }

    @Test fun `dien cho trong phai co cho trong`() {
        assertEquals(1, GameRules.toQuestions(listOf(fill("Thủ đô Việt Nam là ____.")), Difficulty.EASY).size)
        assertEquals(0, GameRules.toQuestions(listOf(fill("Thủ đô Việt Nam là gì?")), Difficulty.EASY).size)
    }

    @Test fun `standard chi giu dung loai cau da chon`() {
        val mixed = listOf(choice(paris, "A"), fill("Thủ đô Việt Nam là ____."))
        val onlyFill = GameRules.toQuestions(mixed, Difficulty.EASY, allowedTypes = listOf(QuestionType.FILL_BLANK))
        assertEquals(listOf(QuestionType.FILL_BLANK), onlyFill.map { it.questionType })
        assertEquals(2, GameRules.toQuestions(mixed, null, GameRules.allowedTypesFor(CreateGameRequestDto.TYPE_MIXED)).size)
    }

    @Test fun `bo cau trung de`() {
        val twice = listOf(choice(paris, "A"), choice(paris, "A", text = "thủ đô của  pháp?"))
        assertEquals(1, GameRules.toQuestions(twice, Difficulty.EASY).size)
    }

    @Test fun `exam thieu cau thi thu thoi gian theo ti le`() {
        assertEquals(12, GameRules.scaledMinutes(minutes = 20, requestedCount = 20, actualCount = 12))
        assertEquals(20, GameRules.scaledMinutes(minutes = 20, requestedCount = 20, actualCount = 20))
        assertEquals(1, GameRules.scaledMinutes(minutes = 1, requestedCount = 20, actualCount = 1))
    }

    @Test fun `luyen tap tu chat - quy dap an trac nghiem ve chu cai`() {
        val items = listOf(
            choice(paris, "Paris"),                               // AI trả nội dung ⇒ "A"
            choice(paris, "C. Nice"),                             // chữ cái kèm nội dung ⇒ "C"
            choice(paris, "Marseille"),                           // không khớp lựa chọn nào ⇒ bỏ
            choice(listOf("1/2", "0,5", "1/3", "1/4"), "A"),      // 2 lựa chọn cùng giá trị ⇒ bỏ
            fill("Thủ đô Việt Nam là ____.")                      // không phải trắc nghiệm ⇒ giữ nguyên
        )
        val result = GameRules.normalizeChoiceAnswers(items)
        assertEquals(listOf("A", "C", "Hà Nội"), result.map { it.correctAnswer })
        assertEquals(paris, result[0].options)                    // không trộn thứ tự
    }

    @Test fun `so cau toi thieu la mot nua`() {
        assertEquals(5, GameRules.minQuestions(10))
        assertEquals(1, GameRules.minQuestions(1))
        assertEquals(8, GameRules.minQuestions(15))
    }
}
