package com.aistudymentor.usecase.chat.understanding

import java.text.Normalizer
import java.util.Locale
import javax.inject.Inject

/**
 * Phân loại ý định câu hỏi tiếng Việt bằng luật (regex/từ khóa) — chạy trên máy, KHÔNG gọi AI.
 * Điểm số chỉ để XẾP HẠNG luật, không phải xác suất đúng. Giữ nguyên NFC, chữ số, dấu thập phân và ký hiệu toán.
 */
class QuestionTypeRouter @Inject constructor() {

    fun classify(raw: String, hasPreviousContext: Boolean = false): QuestionRoute {
        val q = Normalizer.normalize(raw, Normalizer.Form.NFC)
            .lowercase(Locale.forLanguageTag("vi"))
            .replace(Regex("""\s+"""), " ")
            .trim()

        val scores = mutableMapOf<QuestionIntent, Int>()
        fun add(intent: QuestionIntent, points: Int) {
            scores[intent] = (scores[intent] ?: 0) + points
        }
        fun containsAny(vararg terms: String) = terms.any(q::contains)

        val followUp = hasPreviousContext && containsAny(
            "bước trên", "bước trước", "bước 1", "bước 2", "bước 3",
            "ở trên", "đáp án đó", "kết quả đó", "bài vừa rồi",
            "giải thích lại", "tiếp tục", "câu vừa rồi"
        )
        if (followUp) add(QuestionIntent.FOLLOW_UP, 4)

        val formulaQuestion = containsAny("công thức", "biểu thức tổng quát")
        if (formulaQuestion) add(QuestionIntent.FORMULA, 5)

        if (containsAny("định nghĩa", "khái niệm", "là gì", "thế nào là")) {
            add(QuestionIntent.DEFINITION, 4)
        }

        val asksCalculation = containsAny(
            "giải phương trình", "tìm nghiệm", "tìm x", "tính giá trị",
            "tính diện tích", "tính chu vi", "rút gọn biểu thức",
            "tính đạo hàm", "tính tích phân"
        ) || Regex("""(?:^|\s)tính\s+\d""").containsMatchIn(q)

        // "Công thức tính diện tích là gì?" hỏi công thức, không đòi thay số.
        // Nhưng "Tính diện tích ... và giải thích công thức" vẫn phải tính.
        val asksOnlyForFormula = formulaQuestion && q.startsWith("công thức") &&
            !containsAny("và tính", "rồi tính", "thay số", "áp dụng tính")
        if (asksCalculation && !asksOnlyForFormula) {
            add(QuestionIntent.CALCULATION, 5)
        }

        if (containsAny("tại sao", "vì sao", "nguyên nhân", "giải thích vì sao")) {
            add(QuestionIntent.CAUSAL, 5)
        }
        if (containsAny("hướng dẫn", "cách làm", "làm thế nào", "các bước")) {
            add(QuestionIntent.PROCESS, 4)
        }
        if (containsAny("so sánh", "khác nhau", "giống nhau", "phân biệt")) {
            add(QuestionIntent.COMPARISON, 5)
        }
        if (containsAny("phân tích", "đánh giá", "nhận xét")) {
            add(QuestionIntent.ANALYSIS, 4)
        }
        if (containsAny("liệt kê", "kể tên", "hãy nêu các")) {
            add(QuestionIntent.ENUMERATION, 4)
        }
        if (containsAny("viết code", "đoạn code", "sửa lỗi", "debug", "kotlin code")) {
            add(QuestionIntent.CODE, 5)
        }
        if (containsAny("ai là", "ai đã", "ở đâu", "khi nào", "năm nào", "ngày nào")) {
            add(QuestionIntent.FACTUAL, 4)
        }

        // Nhận diện cấu trúc toán để bật kiểm chứng, KHÔNG tự kết luận CALCULATION chỉ vì có dấu =.
        // "/" cố ý KHÔNG tính là toán tử để ngày tháng (2/9) không bị coi là phép chia.
        val hasMath = Regex("""\d+(?:[.,]\d+)?\s*[+*×÷−-]\s*\d+""").containsMatchIn(q) ||
            Regex("""(?:[a-z]\s*(?:\^\s*[23]|[²³]))|(?:\d+\s*=\s*\d+)""").containsMatchIn(q) ||
            Regex("""\d+(?:[.,]\d+)?\s*(?:mm|cm|km|kg|mg|ml|m|g|l)(?:\s|$)""").containsMatchIn(q)

        val selected = scores.filterValues { it >= 4 }.keys.toMutableSet()
        if (selected.isEmpty()) selected += QuestionIntent.GENERAL

        val fresh = containsAny(
            "hôm nay", "hiện tại", "mới nhất", "vừa xảy ra",
            "gần đây", "năm nay", "đang diễn ra"
        )

        return QuestionRoute(
            intents = selected,
            hasMathExpression = hasMath,
            needsFreshLookup = fresh,
            isAmbiguous = selected == setOf(QuestionIntent.GENERAL)
        )
    }
}
