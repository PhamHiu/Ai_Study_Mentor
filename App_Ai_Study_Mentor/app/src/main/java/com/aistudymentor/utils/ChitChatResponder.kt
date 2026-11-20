package com.aistudymentor.utils

import java.text.Normalizer

/**
 * Trả lời NGAY TRÊN MÁY cho tin nhắn chỉ là chào hỏi / cảm thán / cảm ơn ngắn ("hi", "heheh", "cảm ơn"…):
 * không gọi AI, không tốn hạn mức và không chờ. Câu hỏi học tập (có số, ký hiệu toán, hoặc dài) luôn đi AI như bình thường.
 * Hàm thuần, không phụ thuộc Android.
 */
object ChitChatResponder {

    private const val MAX_LENGTH = 28

    private val GREETINGS = setOf(
        "hi", "hello", "helo", "hey", "alo", "chao", "xin chao", "chao ban", "chao ad", "yo", "hola", "oi", "uhm", "um"
    )

    /** Cười / cảm thán kéo dài: heh, hehe, hahaha, hihi, huhu, kkk, lol… */
    private val LAUGHS = Regex("^((he)+h*|(ha)+h*|(hi)+h*|(hu)+|(kk)+k*|lol+|k+)$")

    private val THANKS = setOf("cam on", "cam on ban", "cam on nhieu", "thanks", "thank you", "thank", "thx", "tks", "camon")
    private val ACKS = setOf("ok", "oke", "okay", "okie", "uk", "da", "vang", "duoc", "roger", "tuyet", "hay", "good", "great", "nice", "gioi")
    private val GREETING_WORDS = setOf("hi", "hello", "hey", "chao", "alo", "xin")

    private val NON_LETTER_MARKS = Regex("\\p{Mn}+")
    private val PUNCT = Regex("[!?.,~…]+")
    private val SPACES = Regex("\\s+")
    private val REPEATED = Regex("(.)\\1{2,}")

    /** Câu trả lời tại chỗ cho [message], hoặc `null` nếu không phải chào hỏi (⇒ phải hỏi AI). [firstName] là tên gọi (có thể null). */
    fun respond(message: String, firstName: String?, variant: Int): String? {
        val raw = message.trim()
        if (raw.isEmpty() || raw.length > MAX_LENGTH) return null
        if (raw.any { it.isDigit() || it in "+-*/=^<>()[]{}\\$%" }) return null
        val key = normalize(raw)
        if (key.isEmpty()) return null

        val name = firstName?.trim()?.takeIf { it.isNotBlank() }
        val who = name?.let { " $it" }.orEmpty()
        val pick = { options: List<String> -> options[Math.floorMod(variant, options.size)] }

        return when {
            key in THANKS || THANKS.any { key.startsWith("$it ") } -> pick(
                listOf(
                    "Không có gì đâu$who! Em cứ gửi đề bài hoặc ảnh bài tập, thầy cùng giải với em nhé.",
                    "Thầy rất vui được giúp$who! Chỗ nào chưa hiểu thì em cứ hỏi lại thầy nhé."
                )
            )
            key in ACKS -> pick(
                listOf(
                    "Được rồi$who! Em gửi đề bài hoặc câu hỏi để thầy hướng dẫn từng bước nhé.",
                    "Thầy sẵn sàng rồi$who! Em gửi bài cần giải hoặc ảnh đề bài cho thầy nào."
                )
            )
            key in GREETINGS || LAUGHS.matches(key) || startsWithGreeting(key) -> pick(
                listOf(
                    "Chào$who! Em gửi câu hỏi hoặc ảnh bài tập nhé, thầy sẽ hướng dẫn từng bước.",
                    "Chào$who! Hôm nay em muốn học phần nào? Gửi đề bài hoặc ảnh để thầy giúp em.",
                    "Chào$who 😊 Thầy sẵn sàng rồi, em gửi câu hỏi nào!"
                )
            )
            else -> null
        }
    }

    private fun startsWithGreeting(key: String): Boolean {
        val parts = key.split(' ')
        return parts.size <= 3 && parts.first() in GREETING_WORDS
    }

    /** Bỏ dấu, thường hóa, bỏ dấu câu, rút ký tự lặp từ 3 lần trở lên ("hiiii" → "hii"→ khớp "hi"). */
    private fun normalize(raw: String): String {
        val folded = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
            .replace(NON_LETTER_MARKS, "")
            .replace('đ', 'd')
            .replace(PUNCT, " ")
            .replace(SPACES, " ")
            .trim()
        val squeezed = folded.replace(REPEATED) { it.groupValues[1] + it.groupValues[1] }
        // "hii", "hiii…" ⇒ "hi"
        return if (Regex("^hi+$").matches(squeezed)) "hi" else squeezed
    }
}
