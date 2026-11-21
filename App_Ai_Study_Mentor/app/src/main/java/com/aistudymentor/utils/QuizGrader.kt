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
            else -> isCorrectText(question, answer)
        }
    }

    /**
     * Điền chỗ trống / trả lời ngắn: khớp chữ sau [normalize], HOẶC cùng giá trị số với đáp án
     * (`1/5` = `2/10` = `0,2` = `20%`).
     * Đề yêu cầu "rút gọn" / "tối giản" ⇒ phân số chưa tối giản (`4/8`) không được tính đúng theo giá trị.
     * Không tính đúng theo giá trị khi học sinh chép lại số có sẵn trong đề ("Viết 1/2 dưới dạng số thập phân" ⇒ gõ `1/2`),
     * hoặc khi đề yêu cầu dạng thập phân / phần trăm / hỗn số (và đáp án ở đúng dạng đó) mà câu trả lời khác dạng.
     */
    private fun isCorrectText(question: QuestionEntity, answer: String): Boolean {
        val candidates = (listOf(question.correctAnswer) + question.acceptedAnswers)
            .map(::normalize)
            .filter { it.isNotEmpty() }
        val user = normalize(answer)
        if (user in candidates) return true

        val value = numericValue(user) ?: return false
        if (asksSimplestForm(question) && !isSimplestForm(user)) return false
        if (user in numbersIn(question.questionText)) return false
        requiredForm(question)?.let { if (numberForm(user) != it) return false }
        return candidates.any { candidate -> numericValue(candidate)?.let { sameNumber(it, value) } == true }
    }

    private enum class NumberForm { NUMBER, FRACTION, MIXED, PERCENT }

    /** Dạng viết của 1 câu trả lời số (đã normalize); không phải số ⇒ `null`. */
    private fun numberForm(normalized: String): NumberForm? = when {
        PERCENT.matches(normalized) -> NumberForm.PERCENT
        MIXED.matches(normalized) -> NumberForm.MIXED
        FRACTION.matches(normalized) -> NumberForm.FRACTION
        NUMBER.matches(normalized) -> NumberForm.NUMBER
        else -> null
    }

    /** Các số xuất hiện trong đề (đã normalize): `1/2`, `1 1/5`, `0,5`, `50%`, `3`. */
    private fun numbersIn(questionText: String): Set<String> =
        NUMBER_TOKEN.findAll(normalize(questionText)).map { it.value }.toSet()

    /** Đề yêu cầu viết ở dạng thập phân / phần trăm / hỗn số và đáp án chuẩn đúng dạng đó ⇒ dạng bắt buộc. */
    private fun requiredForm(question: QuestionEntity): NumberForm? {
        val text = normalize(question.questionText)
        val asked = FORM_KEYWORDS.filter { (keyword, _) -> keyword in text }.map { it.second }
        return numberForm(normalize(question.correctAnswer))?.takeIf { it in asked }
    }

    /**
     * Giá trị số của câu trả lời: số nguyên / thập phân (`0.5`, `0,5`), phân số (`2/10`, `-3/4`),
     * hỗn số (`1 1/5`), phần trăm (`50%`). Không phải dạng số ⇒ `null`.
     */
    fun numericValue(text: String): Double? {
        val s = normalize(text)
        PERCENT.matchEntire(s)?.let { return number(it.groupValues[1])?.div(100) }
        MIXED.matchEntire(s)?.let { m ->
            val whole = m.groupValues[2].toDouble()
            val num = m.groupValues[3].toDouble()
            val den = m.groupValues[4].toDouble()
            if (den == 0.0) return null
            val value = whole + num / den
            return if (m.groupValues[1] == "-") -value else value
        }
        FRACTION.matchEntire(s)?.let { m ->
            val num = number(m.groupValues[1]) ?: return null
            val den = number(m.groupValues[2]) ?: return null
            return if (den == 0.0) null else num / den
        }
        return if (NUMBER.matches(s)) number(s) else null
    }

    /** 2 câu trả lời dạng số có cùng giá trị (`12/10` và `6/5`). Một trong 2 không phải số ⇒ `false`. */
    fun sameValue(a: String, b: String): Boolean {
        val x = numericValue(a) ?: return false
        val y = numericValue(b) ?: return false
        return sameNumber(x, y)
    }

    private fun sameNumber(a: Double, b: Double): Boolean =
        kotlin.math.abs(a - b) <= 1e-9 * maxOf(1.0, kotlin.math.abs(a), kotlin.math.abs(b))

    private fun number(text: String): Double? = text.replace(',', '.').toDoubleOrNull()

    private fun asksSimplestForm(question: QuestionEntity): Boolean {
        val text = normalize(question.questionText)
        return "rut gon" in text || "toi gian" in text
    }

    /** Số nguyên, hoặc phân số / hỗn số có phần phân số đã tối giản. Số thập phân, phần trăm ⇒ không tính. */
    private fun isSimplestForm(normalized: String): Boolean {
        if (INTEGER.matches(normalized)) return true
        val parts = MIXED.matchEntire(normalized)?.let { it.groupValues[3] to it.groupValues[4] }
            ?: INT_FRACTION.matchEntire(normalized)?.let { it.groupValues[1] to it.groupValues[2] }
            ?: return false
        val num = parts.first.toLongOrNull()?.let { kotlin.math.abs(it) } ?: return false
        val den = parts.second.toLongOrNull()?.let { kotlin.math.abs(it) } ?: return false
        return den > 1 && gcd(num, den) == 1L
    }

    private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)

    /** Chữ cái của lựa chọn đúng (`A`–`D`) hoặc `null` nếu câu không phải trắc nghiệm hợp lệ. */
    fun correctLetter(question: QuestionEntity): String? =
        question.correctAnswer.trim().uppercase().takeIf { it in LETTERS }

    /** Nội dung các lựa chọn theo thứ tự A–D (bỏ lựa chọn trống). */
    fun options(question: QuestionEntity): List<String> =
        listOfNotNull(question.optionA, question.optionB, question.optionC, question.optionD)
            .filter { it.isNotBlank() }

    private fun isCorrectChoice(question: QuestionEntity, answer: String): Boolean {
        val picked = answer.trim()
        val letter = correctLetter(question) ?: return false
        if (picked.equals(letter, ignoreCase = true)) return true

        // Kiểm tra tiền tố chữ cái: "B", "B.", "B)", "B -", "Đáp án B: ..."
        val match = LETTER_PREFIX_REGEX.matchEntire(picked)
        if (match != null && match.groupValues[1].equals(letter, ignoreCase = true)) {
            return true
        }

        // Người dùng / AI gửi nguyên nội dung lựa chọn thay cho chữ cái
        val correctText = options(question).getOrNull(LETTERS.indexOf(letter)) ?: return false
        val content = match?.groupValues?.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() } ?: picked
        return normalize(content) == normalize(correctText)
    }

    /**
     * Chuẩn hóa để so sánh câu trả lời dạng chữ:
     * chữ thường · bỏ dấu tiếng Việt (`đ` ⇒ `d`) · bỏ ký hiệu LaTeX ($) và Markdown (`)
     * · `²` ⇒ `^2`, `³` ⇒ `^3` · dấu trừ unicode ⇒ `-`
     * · bỏ khoảng trắng quanh dấu toán · gộp khoảng trắng · bỏ dấu chấm cuối câu.
     */
    fun normalize(text: String): String {
        val lower = text.trim().lowercase()
            .replace('đ', 'd')
            .replace("$", "").replace("`", "")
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
    private val LETTER_PREFIX_REGEX = Regex("""(?iu)^(?:(?:đáp án|dap an|phương án|phuong an|answer)\s*:?\s*)?([A-D])(?:\s*[.):\-]\s*(.*))?$""")
    private val DIACRITICS = Regex("\\p{Mn}+")
    private val SPACE_AROUND_OPERATOR = Regex("\\s*([-+*/=^(),])\\s*")
    private val MULTI_SPACE = Regex("\\s+")

    // Dạng số (áp dụng trên chuỗi đã normalize: không dấu cách quanh `/`, `-`)
    private const val NUM = """-?\d+(?:[.,]\d+)?"""
    private val NUMBER = Regex(NUM)
    private val INTEGER = Regex("""-?\d+""")
    private val FRACTION = Regex("""($NUM)/($NUM)""")
    private val INT_FRACTION = Regex("""(-?\d+)/(-?\d+)""")
    private val MIXED = Regex("""(-?)(\d+) (\d+)/(\d+)""")
    private val PERCENT = Regex("""($NUM) ?%""")
    private const val UNUM = """\d+(?:[.,]\d+)?"""
    private val NUMBER_TOKEN = Regex("""\d+ \d+/\d+|$UNUM/$UNUM|$UNUM ?%|$UNUM""")
    private val FORM_KEYWORDS = listOf(
        "thap phan" to NumberForm.NUMBER,
        "phan tram" to NumberForm.PERCENT,
        "hon so" to NumberForm.MIXED
    )
}
