package com.aistudymentor.utils

/**
 * Quy tắc trình bày chữ câu trả lời AI (dùng chung cho cả 3 phong cách Ngắn gọn / Chi tiết / Từng bước).
 * Hàm thuần ⇒ kiểm thử trên JVM; phần tô màu nằm ở `ui/chat/AnswerTextStyle`.
 */
object AnswerTextRules {

    enum class Kind { BLANK, HEADING, TEXT }

    private val INLINE_CODE = Regex("`([^`\n]+)`")
    private val FENCE_LINE = Regex("(?m)^\\s*```.*$")
    private val HASH_HEADING = Regex("(?m)^[ \\t]*#{1,6}[ \\t]*(.+?)[ \\t#]*$")
    private val RULE_LINE = Regex("(?m)^\\s*(?:---+|\\*\\*\\*+|___+)\\s*$")
    private val BULLET = Regex("(?m)^[ \\t]*[-*+][ \\t]+")
    /** Nhãn mà bộ tách bước cần đọc được ở đầu dòng ⇒ bỏ dấu ** bao quanh. */
    private val STRUCTURAL_BOLD = Regex(
        "(?m)^\\*\\*((?:Bước\\s*\\d+|Kết luận|Đáp số|Đáp án|Thử lại|Phân tích đề|ĐK)[^*\n]*)\\*\\*",
        RegexOption.IGNORE_CASE
    )

    private val STEP_HEADING = Regex("^Bước\\s*\\d+\\s*[:.].{0,70}$", RegexOption.IGNORE_CASE)
    private val COLON_HEADING = Regex("^[^.!?]{2,60}:$")
    private val BOLD_LINE = Regex("^\\*\\*([^*]{1,80})\\*\\*:?$")
    /** "I. Bối cảnh chung", "2. Đồ thị", "a) Nhận xét" — mục đứng riêng một dòng. */
    private val NUMBERED_SECTION = Regex("^(?:[IVX]{1,5}|\\d{1,2}|[a-zđ])[.)]\\s+[^:=]{2,70}$")

    /**
     * Làm sạch Markdown nhưng GIỮ `**từ khóa**` và `` `mã` ``: đổi LaTeX sang ký hiệu đọc được (trừ phần mã),
     * `# Tiêu đề` ⇒ dòng `**Tiêu đề**`, gạch đầu dòng ⇒ "• ", bỏ đường kẻ và dấu ``` lẻ.
     */
    fun clean(raw: String): String {
        val readable = buildString {
            var last = 0
            INLINE_CODE.findAll(raw).forEach { m ->
                append(MathText.toReadable(raw.substring(last, m.range.first)))
                append(m.value)
                last = m.range.last + 1
            }
            append(MathText.toReadable(raw.substring(last)))
        }
        return readable
            .replace(FENCE_LINE, "")
            .replace(HASH_HEADING) { m ->
                val title = m.groupValues[1].trim().removeSurrounding("**")
                if (title.startsWith("Bước", ignoreCase = true)) title else "**$title**"
            }
            .replace(RULE_LINE, "")
            .replace("__", "")
            .replace(STRUCTURAL_BOLD, "$1")
            .replace(BULLET, "• ")
            .let { StepSplitter.tightenMathSpacing(it) }
            .replace(Regex("\n{3,}"), "\n\n")
    }

    /** Phân loại từng dòng (đã [clean]) để tô màu tiêu đề. */
    fun classify(lines: List<String>): List<Kind> = lines.mapIndexed { i, line ->
        val t = line.trim()
        val prevBlank = i == 0 || lines[i - 1].isBlank()
        val nextBlank = i == lines.lastIndex || lines[i + 1].isBlank()
        when {
            t.isEmpty() -> Kind.BLANK
            STEP_HEADING.matches(t) || BOLD_LINE.matches(t) -> Kind.HEADING
            // Dòng kết thúc bằng ":" chỉ là tiêu đề khi ngắn (câu dài dẫn vào danh sách vẫn là chữ thường).
            COLON_HEADING.matches(t) && t.split(' ').size <= 8 -> Kind.HEADING
            prevBlank && NUMBERED_SECTION.matches(t) && t.last() !in ".;,!?" -> Kind.HEADING
            prevBlank && nextBlank && i < lines.lastIndex && isShortTitle(t) -> Kind.HEADING
            else -> Kind.TEXT
        }
    }

    /**
     * Độ dài nhãn đầu gạch đầu dòng "• Nhãn: nội dung" (vd "• Vĩ độ:", "• Phía bắc và đông bắc:") để in đậm như từ khóa;
     * 0 nếu dòng không có nhãn ngắn (≤ 6 từ, không chứa phép tính).
     */
    fun bulletLabelLength(line: String): Int {
        val body = line.trimStart()
        if (!body.startsWith("•")) return 0
        val colon = body.indexOf(':')
        if (colon < 3) return 0
        val label = body.substring(1, colon).trim()
        val ok = label.isNotEmpty() && label.split(' ').size <= 6 && label.none { it in "=<>+*`" }
        return if (ok) colon + 1 else 0
    }

    /** Dòng ngắn đứng riêng một đoạn, viết hoa đầu, không phải câu / phép tính (vd "Mở rộng bản chất"). */
    private fun isShortTitle(t: String): Boolean =
        t.length <= 50 && t.split(' ').size <= 8 && t.first().isUpperCase() &&
            t.last() !in ".;,!?:" && t.none { it in "=<>+→⇒⇔•|" }
}
