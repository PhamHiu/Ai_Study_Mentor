package com.aistudymentor.utils

import com.aistudymentor.data.local.entity.QuestionEntity
import java.text.Normalizer

/**
 * Chấm câu trả lời NGAY TRÊN MÁY (F27; 06, Mục 9.3). Đây là nơi chấm DUY NHẤT của hệ thống —
 * server không chấm lại, điểm máy chấm là kết quả chính thức (OD-14). Chủ: C.
 *
 * Hàm thuần (không Android, không DB) ⇒ UseCase gọi trực tiếp được (luật A7) và test bằng JUnit thường.
 *
 * Quy ước đáp án:
 * - Trắc nghiệm: `correct_answer` là chữ cái `A`–`D`. Người dùng gửi chữ cái của lựa chọn;
 *   gửi nguyên nội dung lựa chọn cũng được chấp nhận.
 * - Điền chỗ trống / trả lời ngắn: so với `correct_answer` + `accepted_answers` sau khi [normalize]
 *   (không phân biệt hoa thường, dấu tiếng Việt, khoảng trắng thừa; `b^2-4ac` = `b²−4ac`).
 */
object QuizGrader {

    /** Kết quả chấm 1 câu. */
    data class Grade(val isCorrect: Boolean, val pointsEarned: Double)

    /** Chấm 1 câu: đúng ⇒ được trọn `points` của câu, sai / bỏ trống ⇒ 0 điểm. */
    fun grade(question: QuestionEntity, answer: String?): Grade {
        val correct = isCorrect(question, answer)
        return Grade(correct, if (correct) question.points else 0.0)
    }

    fun isCorrect(question: QuestionEntity, answer: String?): Boolean {
        if (answer.isNullOrBlank()) return false
        return when (question.questionType) {
            AppConstants.QuestionType.MULTIPLE_CHOICE -> isCorrectChoice(question, answer)
            else -> normalize(answer) in (listOf(question.correctAnswer) + question.acceptedAnswers)
                .map(::normalize)
                .filter { it.isNotEmpty() }
        }
    }

    /** Chữ cái của lựa chọn đúng (`A`–`D`) hoặc `null` nếu câu không phải trắc nghiệm hợp lệ. */
    fun correctLetter(question: QuestionEntity): String? =
        question.correctAnswer.trim().uppercase().takeIf { it in LETTERS }

    /** Nội dung các lựa chọn theo thứ tự A–D (bỏ lựa chọn trống). */
    fun options(question: QuestionEntity): List<String> =
        listOfNotNull(question.optionA, question.optionB, question.optionC, question.optionD)
            .filter { it.isNotBlank() }

    private fun isCorrectChoice(question: QuestionEntity, answer: String): Boolean {
        val picked = answer.trim()
        if (picked.equals(question.correctAnswer.trim(), ignoreCase = true)) return true
        // Người dùng / AI gửi nguyên nội dung lựa chọn thay cho chữ cái
        val letter = correctLetter(question) ?: return false
        val correctText = options(question).getOrNull(LETTERS.indexOf(letter)) ?: return false
        return normalize(picked) == normalize(correctText)
    }

    /**
     * Chuẩn hóa để so sánh câu trả lời dạng chữ:
     * chữ thường · bỏ dấu tiếng Việt (`đ` ⇒ `d`) · `²` ⇒ `^2`, `³` ⇒ `^3` · dấu trừ unicode ⇒ `-`
     * · bỏ khoảng trắng quanh dấu toán · gộp khoảng trắng · bỏ dấu chấm cuối câu.
     */
    fun normalize(text: String): String {
        val lower = text.trim().lowercase()
            .replace('đ', 'd')
            .replace("²", "^2").replace("³", "^3")
            .replace('−', '-').replace('–', '-').replace('×', '*').replace('·', '*')
        return Normalizer.normalize(lower, Normalizer.Form.NFD)
            .replace(DIACRITICS, "")
            .replace(SPACE_AROUND_OPERATOR, "$1")
            .replace(MULTI_SPACE, " ")
            .trim()
            .trimEnd('.')
            .trim()
    }

    private val LETTERS = listOf("A", "B", "C", "D")
    private val DIACRITICS = Regex("\\p{Mn}+")
    private val SPACE_AROUND_OPERATOR = Regex("\\s*([-+*/=^(),])\\s*")
    private val MULTI_SPACE = Regex("\\s+")
}
