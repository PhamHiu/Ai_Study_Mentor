package com.aistudymentor.usecase.chat

import com.aistudymentor.data.repository.ChatRepositoryImpl
import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.data.repository.SavedQuestionResult
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import java.text.Normalizer
import java.util.Locale
import javax.inject.Inject

/**
 * [Bước 7 — UseCase] Bước 1 của luồng Hỏi AI: kiểm tra hợp lệ (chặn từ ngữ tục tĩu / chửi bậy Tiếng Việt,
 * Tiếng Anh, viết tắt) và lưu câu hỏi vào Room với `request_state = RECEIVED` (F06, F07, F15, F45; 06, Mục 5.2 & 9.2; Chủ: B).
 *
 * Tuân thủ luật A4 & A7:
 * - Lưu câu hỏi (hoặc tin nhắn bị che mờ khi vi phạm) vào Room ngay lập tức để `ChatFragment` hiện qua `Flow`.
 * - Không gọi `GetAiAnswerUseCase` bên trong (ViewModel gọi nối tiếp theo luật A7).
 */
class AskQuestionUseCase @Inject constructor(
    private val chatRepository: IChatRepository
) {
    suspend operator fun invoke(
        conversationLocalId: Long?,
        questionText: String,
        localAttachmentPath: String? = null
    ): AppResult<SavedQuestionResult> {
        val trimmed = questionText.trim()
        if (trimmed.isEmpty() && localAttachmentPath.isNullOrBlank()) {
            return AppResult.Error(
                AppConstants.ErrorCode.VALIDATION,
                "Vui lòng nhập nội dung câu hỏi hoặc đính kèm ảnh/PDF đề bài."
            )
        }

        if (trimmed.length > MAX_QUESTION_LENGTH) {
            return AppResult.Error(
                AppConstants.ErrorCode.VALIDATION,
                "Câu hỏi quá dài (tối đa $MAX_QUESTION_LENGTH ký tự)."
            )
        }

        if (containsBlockedContent(trimmed)) {
            val convId = recordBlockedQuestion(conversationLocalId, trimmed)
            return AppResult.Error(
                AppConstants.ErrorCode.VALIDATION,
                "$BLOCKED_CONV_PREFIX$convId"
            )
        }

        return chatRepository.saveQuestion(
            conversationLocalId = conversationLocalId,
            questionText = trimmed,
            localAttachmentPath = localAttachmentPath
        )
    }

    /**
     * Lưu tin nhắn bị che mờ (`••••• •••• ••••••• •••`) kèm thẻ đỏ "Câu hỏi chưa được gửi" vào hội thoại (`#m-guard`).
     */
    suspend fun recordBlockedQuestion(conversationLocalId: Long?, rawText: String): Long {
        val masked = maskProfaneText(rawText)
        return chatRepository.saveGuardMessage(
            conversationLocalId = conversationLocalId,
            encodedContent = "${ChatRepositoryImpl.BLOCKED_MESSAGE_PREFIX}$masked"
        )
    }

    /**
     * Lưu thẻ cảnh báo "Bạn đang gửi quá nhanh" vào hội thoại (`#m-guard`).
     */
    suspend fun recordRateLimit(conversationLocalId: Long?, secondsLeft: Int = 20): Long {
        return chatRepository.saveGuardMessage(
            conversationLocalId = conversationLocalId,
            encodedContent = "${ChatRepositoryImpl.RATE_LIMIT_MESSAGE_PREFIX}$secondsLeft"
        )
    }

    /**
     * Lưu thẻ "Đã dùng hết 30/30 câu hỏi hôm nay" vào hội thoại (`#m-guard`).
     */
    suspend fun recordQuotaExceeded(
        conversationLocalId: Long?,
        maxQuota: Int = AppConstants.Defaults.CHAT_PER_DAY
    ): Long {
        return chatRepository.saveGuardMessage(
            conversationLocalId = conversationLocalId,
            encodedContent = "${ChatRepositoryImpl.QUOTA_MESSAGE_PREFIX}$maxQuota"
        )
    }

    companion object {
        const val MAX_QUESTION_LENGTH = 2000
        const val BLOCKED_CONV_PREFIX = "BLOCKED_CONV:"

        /**
         * Biến chuỗi câu hỏi vi phạm thành các dấu chấm tròn `••••• •••• ••••••• •••` giống hệt `#m-guard`.
         */
        fun maskProfaneText(raw: String): String {
            val words = raw.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            if (words.size >= 3) {
                return words.take(6).joinToString(" ") { w ->
                    "•".repeat(w.length.coerceIn(3, 8))
                }
            }
            return "••••• •••• ••••••• •••"
        }

        /**
         * Kiểm tra toàn diện từ ngữ tục tĩu, chửi bậy, thiếu văn hóa (Tầng 1 — Keyword & Obfuscation Filter):
         * - Tiếng Việt có dấu & không dấu
         * - Từ viết tắt / tiếng lóng (đm, dm, dkm, vcl, vl, cc, cl, đéo, lồn, cặc...)
         * - Tiếng Anh & viết tắt tiếng Anh (fuck, shit, bitch, wtf, stfu, dick, pussy, ass...)
         * - Cố tình chèn ký tự đặc biệt (*, @, $, !, 0, 1, 3, 4), dấu chấm/gạch hoặc dấu cách (vd: f*ck, đ.m, v c l, n g u)
         */
        fun containsBlockedContent(input: String): Boolean {
            if (input.isBlank()) return false

            val lower = input.lowercase(Locale.ROOT)
                .replace(Regex("([a-zA-Zà-ỹÀ-Ỹ])\\1{2,}"), "$1")

            // 1. Cụm từ có dấu & tiếng Anh rõ ràng
            if (BLOCKED_PHRASES_RAW.any { phrase -> lower.contains(phrase) }) {
                return true
            }

            // 2. Chuẩn hóa Leetspeak (@->a, 0->o, 1/!->i, 3->e, 4->a, $->s) & bỏ dấu tiếng Việt
            val deLeeted = normalizeLeetAndSymbols(lower)
            val ascii = removeDiacritics(deLeeted)
            if (BLOCKED_PHRASES_ASCII.any { phrase -> ascii.contains(phrase) }) {
                return true
            }

            // 3. Từ đơn / từ viết tắt (so khớp theo ranh giới từ để không chặn nhầm từ học thuật như "clorua", "cacbon")
            val rawTokens = lower.split(Regex("[^\\p{L}\\p{N}+*]+")).filter { it.isNotBlank() }
            if (rawTokens.any { token -> token in BLOCKED_TOKENS_RAW }) {
                return true
            }

            val asciiTokens = ascii.split(Regex("[^a-z0-9+*]+")).filter { it.isNotBlank() }
            if (asciiTokens.any { token -> token in BLOCKED_TOKENS_ASCII }) {
                return true
            }

            // 4. Kiểm tra trường hợp cố tình chèn dấu chấm / gạch / sao / khoảng trắng giữa các chữ cái đơn (vd: v c l, f u c k, s h i t, b i t c h)
            val collapsedSpaced = ascii.replace(Regex("(?<=\\b[a-z])[._*\\s-]+(?=[a-z]\\b)"), "")
            val collapsedTokens = collapsedSpaced.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
            if (collapsedTokens.any { token -> token in SPACED_OBFUSCATION_TARGETS }) {
                return true
            }

            // 5. Tầng Contextual Toxicity Scorer (phát hiện câu xúc phạm / công kích cá nhân theo ngữ cảnh)
            if (computeContextualToxicityScore(lower, asciiTokens) >= 1.0f) {
                return true
            }

            return false
        }

        /**
         * Tính điểm độc hại theo ngữ cảnh (Contextual Toxicity Scorer):
         * Phát hiện tổ hợp đại từ nhân xưng gay gắt ("mày", "thằng", "con", "đồ", "bọn", "lũ")
         * đi kèm từ miệt thị ("ngu", "đần", "điên", "khùng", "chó", "lợn", "rác rưởi", "vô học", "mất dạy", "cút", "câm").
         */
        private fun computeContextualToxicityScore(rawLower: String, asciiTokens: List<String>): Float {
            var score = 0f
            val pronouns = setOf("mày", "thằng", "đồ", "lũ", "bọn")
            val insults = setOf("ngu", "đần", "điên", "khùng", "chó", "lợn", "cút", "câm", "nhục", "dốt")
            val rawWords = rawLower.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
            val hasPronoun = rawWords.any { it in pronouns }
            val hasInsult = rawWords.any { it in insults }
            if (hasPronoun && hasInsult) {
                score += 1.0f
            }
            if (asciiTokens.contains("you") && (asciiTokens.contains("stupid") || asciiTokens.contains("dumb") || asciiTokens.contains("idiot"))) {
                score += 1.0f
            }
            return score
        }

        private fun normalizeLeetAndSymbols(str: String): String {
            return str
                .replace('@', 'a')
                .replace('$', 's')
                .replace('!', 'i')
                .replace(Regex("(?<=\\p{L})0(?=\\p{L})"), "o")
                .replace(Regex("(?<=\\p{L})1(?=\\p{L})"), "i")
                .replace(Regex("(?<=\\p{L})3(?=\\p{L})"), "e")
                .replace(Regex("(?<=\\p{L})4(?=\\p{L})"), "a")
                .replace("f*ck", "fuck")
                .replace("f**k", "fuck")
                .replace("sh*t", "shit")
                .replace("b*tch", "bitch")
                .replace("d*ck", "dick")
                .replace("đ*t", "địt")
                .replace("d*t", "dit")
                .replace("l*n", "lồn")
                .replace("c*c", "cặc")
        }

        private fun removeDiacritics(str: String): String {
            return Normalizer.normalize(str, Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                .replace('đ', 'd')
                .replace('Đ', 'd')
        }

        private val SPACED_OBFUSCATION_TARGETS = setOf(
            "fuck", "shit", "bitch", "dick", "pussy", "cunt", "asshole",
            "vcl", "vkl", "dkm", "dmm", "dcmm", "clgt", "cmnr", "ditme", "conmemay", "vaicalon", "vailon"
        )

        private val BLOCKED_PHRASES_RAW = listOf(
            // Tiếng Việt có dấu
            "địt mẹ", "địt con mẹ", "địt cụ", "địt bố", "địt cha", "đéo mẹ",
            "mẹ mày", "con mẹ mày", "mả mẹ", "bố mày", "cha mày", "ông nội mày", "bà nội mày",
            "chó đẻ", "đồ chó", "con chó", "thằng chó", "óc chó", "não chó", "não lợn",
            "đồ ngu", "ngu dốt", "ngu ngốc", "ngu xuẩn", "ngu si", "ngu vl", "ngu vcl", "ngu lol",
            "thằng ngu", "con ngu", "đồ điên", "thằng điên", "con điên", "đần độn",
            "khốn nạn", "súc vật", "súc sinh", "mất dạy", "vô học", "bố láo", "láo toét",
            "vãi lồn", "vãi cả lồn", "vãi đái", "vãi cứt", "cái lồn", "con lồn", "mặt lồn",
            "con cặc", "củ cặc", "đầu buồi", "con đĩ", "đồ đĩ", "câm mồm", "im mồm", "cút đi",
            "chửi thề", "chửi bậy", "tục tĩu", "khiêu dâm", "mại dâm", "hiếp dâm", "ấu dâm",
            "bạo lực", "đánh bạc", "cá độ", "18+",
            // Tiếng Anh cụm từ / từ nhạy cảm
            "motherfucker", "motherfuck", "son of a bitch", "bullshit", "asshole", "a\$\$hole",
            "dumbass", "jackass", "dickhead", "bastard", "f*ck", "f**k", "sh*t", "b*tch",
            "pornhub", "xvideos", "xnxx", "hentai", "onlyfans"
        )

        private val BLOCKED_PHRASES_ASCII = listOf(
            "dit me", "dit con me", "dit cu", "me may", "con me may", "ma me", "bo may", "cha may",
            "cho de", "do cho", "oc cho", "nao cho", "nao lon", "do ngu", "ngu dot", "ngu ngoc",
            "ngu xuan", "ngu vl", "ngu vcl", "ngu lol", "thang ngu", "con ngu", "do dien",
            "thang dien", "con dien", "dan don", "khon nan", "suc vat", "suc sinh", "mat day",
            "vo hoc", "bo lao", "lao toet", "vai lon", "vai ca lon", "vai dai", "vai cut",
            "cai lon", "con lon", "mat lon", "con cac", "cu cac", "dau buoi", "con di", "do di",
            "cam mom", "im mom", "cut di", "chui the", "chui bay", "khieu dam", "mai dam", "hiep dam"
        )

        private val BLOCKED_TOKENS_RAW = setOf(
            // Tiếng Việt từ đơn & viết tắt (có dấu chính xác để không trùng từ 'các', 'lớn')
            "đm", "đkm", "đmm", "đcm", "đcmm", "vcl", "vl", "vkl", "vler", "clgt", "ccc",
            "cmn", "cmnr", "sml", "loz", "lồz", "lz", "cặc", "kặc", "lồn", "buồi", "địt", "đéo",
            "đếch", "đĩ", "điếm", "cứt", "ngu", "đần",
            // Tiếng Anh từ đơn & viết tắt
            "fuck", "fck", "fuk", "fuq", "fuxk", "fvck", "fucker", "fucking",
            "shit", "shitty", "bitch", "biatch", "dick", "cock", "pussy", "cunt",
            "whore", "slut", "retard", "nigga", "nigger", "faggot", "prick", "twat", "wanker",
            "wtf", "stfu", "gtfo", "lmfao", "mf", "mofo", "idiot", "moron",
            "porn", "sex", "xxx", "nude", "naked", "nsfw", "hack", "cheat"
        )

        private val BLOCKED_TOKENS_ASCII = setOf(
            // Từ viết tắt không dấu (không chứa 'cac', 'lon', 'dit', 'deo' đơn lẻ để tránh trùng 'các', 'lớn', 'đeo')
            "dm", "dkm", "dmm", "dcm", "dcmm", "vcl", "vl", "vkl", "vler", "clgt", "ccc",
            "cmn", "cmnr", "sml", "loz", "lz", "kac",   // không có "buoi": trùng "buổi" (buổi học) khi bỏ dấu — "buồi" đã chặn ở danh sách có dấu
            "fuck", "fck", "fuk", "fuq", "fuxk", "fvck", "fucker", "fucking",
            "shit", "shitty", "bitch", "biatch", "dick", "cock", "pussy", "cunt",
            "whore", "slut", "retard", "nigga", "nigger", "faggot", "prick", "twat", "wanker",
            "wtf", "stfu", "gtfo", "lmfao", "mf", "mofo", "idiot", "moron",
            "porn", "sex", "xxx", "nude", "naked", "nsfw", "hack", "cheat"
        )
    }
}
