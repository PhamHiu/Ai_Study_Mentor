package com.aistudymentor.utils

import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.utils.AppConstants.Difficulty
import com.aistudymentor.utils.AppConstants.QuestionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit test cho [QuizGrader] — chạy trên máy tính, không cần emulator (Run ▶ cạnh tên lớp). */
class QuizGraderTest {

    private fun question(
        type: String,
        correct: String,
        accepted: List<String> = emptyList(),
        points: Double = 20.0
    ) = QuestionEntity(
        quizLocalId = 1, questionText = "?", questionType = type,
        optionA = "Vô nghiệm", optionB = "Một nghiệm kép x = 2", optionC = "Hai nghiệm phân biệt", optionD = "Vô số nghiệm",
        correctAnswer = correct, acceptedAnswers = accepted,
        difficultyQuestions = Difficulty.MEDIUM, points = points, position = 1
    )

    // ── Trắc nghiệm ──

    @Test fun `trac nghiem - dung chu cai, khong phan biet hoa thuong`() {
        val q = question(QuestionType.MULTIPLE_CHOICE, "B")
        assertTrue(QuizGrader.isCorrect(q, "B"))
        assertTrue(QuizGrader.isCorrect(q, " b "))
        assertFalse(QuizGrader.isCorrect(q, "A"))
    }

    @Test fun `trac nghiem - gui noi dung lua chon cung duoc cham dung`() {
        val q = question(QuestionType.MULTIPLE_CHOICE, "B")
        assertTrue(QuizGrader.isCorrect(q, "Một nghiệm kép x = 2"))
        assertFalse(QuizGrader.isCorrect(q, "Vô nghiệm"))
    }

    // ── Điền chỗ trống / trả lời ngắn ──

    @Test fun `dien cho trong - bo dau, khoang trang, ky hieu mu`() {
        val q = question(QuestionType.FILL_BLANK, "b²-4ac", accepted = listOf("b^2-4ac"))
        assertTrue(QuizGrader.isCorrect(q, "b^2 - 4ac"))
        assertTrue(QuizGrader.isCorrect(q, "B² − 4AC"))
        assertFalse(QuizGrader.isCorrect(q, "b-4ac"))
    }

    @Test fun `tra loi ngan - chap nhan danh sach dap an thay the`() {
        val q = question(QuestionType.SHORT_ANSWER, "0", accepted = listOf("không", "bằng 0"))
        assertTrue(QuizGrader.isCorrect(q, "0"))
        assertTrue(QuizGrader.isCorrect(q, "Không"))
        assertTrue(QuizGrader.isCorrect(q, "khong"))
        assertTrue(QuizGrader.isCorrect(q, "Bằng 0."))
        assertFalse(QuizGrader.isCorrect(q, "1"))
    }

    @Test fun `bo trong thi sai`() {
        val q = question(QuestionType.SHORT_ANSWER, "7")
        assertFalse(QuizGrader.isCorrect(q, ""))
        assertFalse(QuizGrader.isCorrect(q, "   "))
        assertFalse(QuizGrader.isCorrect(q, null))
    }

    // ── Điểm ──

    @Test fun `grade - dung duoc tron diem, sai 0 diem`() {
        val q = question(QuestionType.SHORT_ANSWER, "7", points = 30.0)
        assertEquals(QuizGrader.Grade(true, 30.0), QuizGrader.grade(q, "7"))
        assertEquals(QuizGrader.Grade(false, 0.0), QuizGrader.grade(q, "8"))
    }

    @Test fun `normalize - chu d va dau tieng Viet`() {
        assertEquals("dao ham bang 0", QuizGrader.normalize("  Đạo   hàm bằng 0. "))
    }

    @Test fun `trac nghiem - gui kem tien to B dot va B ngoac`() {
        val q = question(QuestionType.MULTIPLE_CHOICE, "B")
        assertTrue(QuizGrader.isCorrect(q, "B. Một nghiệm kép x = 2"))
        assertTrue(QuizGrader.isCorrect(q, "B) Một nghiệm kép x = 2"))
        assertTrue(QuizGrader.isCorrect(q, "Đáp án B"))
        assertTrue(QuizGrader.isCorrect(q, "b."))
        assertFalse(QuizGrader.isCorrect(q, "A. Vô nghiệm"))
    }

    // ── Cùng giá trị số ──

    private fun fill(correct: String, text: String = "1/10 + 1/10 = ____", accepted: List<String> = emptyList()) =
        question(QuestionType.FILL_BLANK, correct, accepted).copy(questionText = text)

    @Test fun `dien cho trong - phan so tuong duong duoc tinh dung`() {
        val q = fill("2/10")
        listOf("2/10", "1/5", "0,2", "0.2", "20%", "2 / 10").forEach { assertTrue("phải đúng: $it", QuizGrader.isCorrect(q, it)) }
        listOf("1/10", "2/5", "0,3", "1/0", "hai phần mười").forEach { assertFalse("phải sai: $it", QuizGrader.isCorrect(q, it)) }
    }

    @Test fun `dien cho trong - hon so va so am`() {
        assertTrue(QuizGrader.isCorrect(fill("12/10"), "1 1/5"))
        assertTrue(QuizGrader.isCorrect(fill("12/10"), "6/5"))
        assertTrue(QuizGrader.isCorrect(fill("-3/4"), "-0,75"))
        assertFalse(QuizGrader.isCorrect(fill("-3/4"), "3/4"))
    }

    @Test fun `rut gon - khong nhan phan so chua toi gian`() {
        val q = question(QuestionType.SHORT_ANSWER, "1/2", accepted = listOf("0.5", "0,5")).copy(questionText = "Rút gọn 4/8")
        assertTrue(QuizGrader.isCorrect(q, "1/2"))
        assertTrue(QuizGrader.isCorrect(q, "0,5"))          // có trong accepted_answers
        assertFalse(QuizGrader.isCorrect(q, "4/8"))
        assertFalse(QuizGrader.isCorrect(q, "2/4"))
        assertFalse(QuizGrader.isCorrect(q, "50%"))         // không phải dạng tối giản, không có trong accepted
    }

    @Test fun `doi dang - chep lai so trong de khong duoc tinh dung`() {
        val q = fill("0,5", text = "Viết 1/2 dưới dạng số thập phân: ____")
        assertTrue(QuizGrader.isCorrect(q, "0,5"))
        assertTrue(QuizGrader.isCorrect(q, "0.5"))
        assertFalse(QuizGrader.isCorrect(q, "1/2"))          // chép lại số trong đề
        assertFalse(QuizGrader.isCorrect(q, "2/4"))          // đề yêu cầu số thập phân

        val toFraction = fill("1/2", text = "Viết 0,5 dưới dạng phân số")
        assertTrue(QuizGrader.isCorrect(toFraction, "1/2"))
        assertTrue(QuizGrader.isCorrect(toFraction, "2/4"))
        assertFalse(QuizGrader.isCorrect(toFraction, "0,5"))

        val toPercent = fill("25%", text = "Đổi 1/4 ra phần trăm")
        assertTrue(QuizGrader.isCorrect(toPercent, "25 %"))
        assertFalse(QuizGrader.isCorrect(toPercent, "1/4"))
        assertFalse(QuizGrader.isCorrect(toPercent, "0,25"))

        val toMixed = fill("1 1/5", text = "Viết 6/5 dưới dạng hỗn số")
        assertFalse(QuizGrader.isCorrect(toMixed, "6/5"))
        assertFalse(QuizGrader.isCorrect(toMixed, "12/10"))
    }

    @Test fun `doi dang - dap an khac dang co trong accepted van dung`() {
        val q = fill("0,5", text = "Viết 1/2 dưới dạng số thập phân", accepted = listOf("1/2"))
        assertTrue(QuizGrader.isCorrect(q, "1/2"))           // AI đã chủ động chấp nhận ⇒ vẫn đúng
    }

    @Test fun `numericValue va sameValue`() {
        assertEquals(0.2, QuizGrader.numericValue("1/5")!!, 1e-12)
        assertEquals(1.2, QuizGrader.numericValue("1 1/5")!!, 1e-12)
        assertEquals(0.5, QuizGrader.numericValue("50 %")!!, 1e-12)
        assertEquals(null, QuizGrader.numericValue("x = 2"))
        assertEquals(null, QuizGrader.numericValue("3/0"))
        assertTrue(QuizGrader.sameValue("12/10", "6/5"))
        assertFalse(QuizGrader.sameValue("12/10", "12/20"))
        assertFalse(QuizGrader.sameValue("Paris", "Paris"))  // không phải số ⇒ không so theo giá trị
    }

    @Test fun `dien cho trong - ky hieu LaTeX dollar va Markdown backtick`() {
        val q = question(QuestionType.FILL_BLANK, "\$x = 2\$")
        assertTrue(QuizGrader.isCorrect(q, "x = 2"))
        assertTrue(QuizGrader.isCorrect(q, "\$x = 2\$"))

        val q2 = question(QuestionType.SHORT_ANSWER, "`sin(x)`")
        assertTrue(QuizGrader.isCorrect(q2, "sin(x)"))
    }
}
