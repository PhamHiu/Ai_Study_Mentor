package com.aistudymentor.utils

import java.math.BigDecimal
import java.security.MessageDigest
import java.text.Normalizer

/**
 * Phát hiện câu hỏi trùng 0 TOKEN (chạy hoàn toàn trên máy, không gọi AI).
 *
 * Quy trình: chuẩn hóa nghiêm ngặt → khóa SHA-256 → xếp hạng bằng Dice trên trigram ký tự → các "chốt chặn cứng"
 * (số thập phân, toán tử, đơn vị, ý định, phủ định). Không bao giờ coi "1,5" = "15" hay "2x²−7x+3" = "2x²−7x+5".
 * Mặc định [Result.canReuseAnswer] = false: chỉ GỢI Ý mở hội thoại cũ, không tự thay câu trả lời mới.
 */
object DuplicateDetector {

    const val CANONICALIZER_VERSION = 1

    enum class Kind { EXACT, RELATED, DISTINCT, UNCERTAIN }

    data class Result(val kind: Kind, val score: Float, val canReuseAnswer: Boolean = false)

    private const val RELATED_MIN = 0.72f

    /** Chuẩn hóa: NFC, chữ thường, giữ ký hiệu toán, gộp khoảng trắng; KHÔNG gộp dấu phẩy/chấm thập phân. */
    fun canonicalize(raw: String): String {
        var s = Normalizer.normalize(raw, Normalizer.Form.NFC).lowercase()
        s = s.replace('−', '-').replace('–', '-').replace('—', '-')
            .replace('×', '*').replace('·', '*').replace('÷', '/')
            .replace("²", "^2").replace("³", "^3")
            .replace(' ', ' ')
        s = s.replace(Regex("[\\p{Cntrl}]"), " ")
        // bỏ dấu câu cuối câu, giữ , . giữa chữ số và các toán tử
        s = s.replace(Regex("[?!;:\"'`“”‘’]"), " ")
        s = s.replace(Regex("\\s+"), " ").trim().trimEnd('.', ',')
        return s
    }

    fun strictKey(raw: String): String = sha256(canonicalize(raw))

    /** Số (giữ nguyên dạng thập phân), toán tử và đơn vị hợp thành "chữ ký" cứng của đề. */
    fun hardSignature(raw: String): String {
        val c = canonicalize(raw)
        val numbers = Regex("\\d+(?:[.,]\\d+)?").findAll(c).map { normalizeNumber(it.value) }.toList()
        val ops = c.filter { it in "+-*/=<>^%√" || it == '≤' || it == '≥' || it == '≠' }
        return numbers.joinToString(",") + "|" + ops
    }

    private fun normalizeNumber(n: String): String =
        runCatching { BigDecimal(n.replace(',', '.')).stripTrailingZeros().toPlainString() }.getOrDefault(n)

    /** Ý định: diện tích ≠ chu vi ≠ giải… và phủ định đổi nghĩa bài toán. */
    private fun intentTags(c: String): Set<String> = buildSet {
        if ("diện tích" in c) add("AREA")
        if ("chu vi" in c) add("PERIMETER")
        if ("thể tích" in c) add("VOLUME")
        if ("đạo hàm" in c) add("DERIV")
        if ("tích phân" in c || "nguyên hàm" in c) add("INTEG")
        if ("giải" in c) add("SOLVE")
        if ("rút gọn" in c) add("SIMPLIFY")
        if ("phân tích" in c) add("FACTOR")
        if ("tính" in c) add("CALC")
        if (Regex("\\b(không|chẳng|chưa|trừ|ngoại trừ)\\b").containsMatchIn(c)) add("NEG")
    }

    private fun trigrams(s: String): Map<String, Int> {
        val t = " $s "
        val m = HashMap<String, Int>()
        for (i in 0..t.length - 3) m.merge(t.substring(i, i + 3), 1, Int::plus)
        return m
    }

    fun dice(a: String, b: String): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val ta = trigrams(a); val tb = trigrams(b)
        var inter = 0
        for ((k, v) in ta) inter += minOf(v, tb[k] ?: 0)
        val total = ta.values.sum() + tb.values.sum()
        return if (total == 0) 0f else 2f * inter / total
    }

    fun compare(newQuestion: String, oldQuestion: String): Result {
        val a = canonicalize(newQuestion)
        val b = canonicalize(oldQuestion)
        if (a.length < 4 || b.length < 4) return Result(Kind.DISTINCT, 0f)
        if (a == b) return Result(Kind.EXACT, 1f)
        // Chốt chặn cứng: khác số/toán tử/ý định ⇒ KHÔNG BAO GIỜ coi là trùng.
        if (hardSignature(a) != hardSignature(b)) return Result(Kind.DISTINCT, 0f)
        if (intentTags(a) != intentTags(b)) return Result(Kind.DISTINCT, 0f)
        val score = dice(a, b)
        return when {
            score >= 0.9f -> Result(Kind.RELATED, score)
            score >= RELATED_MIN -> Result(Kind.UNCERTAIN, score)
            else -> Result(Kind.DISTINCT, score)
        }
    }

    /** `true` nếu đủ giống để gợi ý "mở hội thoại cũ" (EXACT hoặc RELATED). */
    fun isSuggestable(r: Result): Boolean = r.kind == Kind.EXACT || r.kind == Kind.RELATED

    private fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
