package com.aistudymentor.utils

/**
 * Chuẩn hóa nội dung câu hỏi / đáp án / giải thích do AI sinh trước khi hiện ở màn làm bài và kết quả. Chủ: C.
 *
 * AI trả chữ tự do nên hay lẫn ký hiệu Markdown (`**đậm**`, `# tiêu đề`), LaTeX (`$\frac{a}{b}$`, `x^2`),
 * code (`` `x = 1` ``, khối ```` ``` ````) và dấu câu đặt sai chỗ. Hàm ở đây chỉ **phân tích chữ** (hàm thuần,
 * không dùng Android ⇒ test được bằng JUnit); việc tô đậm / đổi font / tô màu do `ui/game/QuizTextRenderer` làm.
 *
 * Quy tắc:
 * - **Tiêu đề đậm, nội dung thường:** dòng `# …`, chữ trong `**…**` và nhãn ngắn đầu dòng (`Đáp án:`, `Bước 1:`) là đậm.
 * - **Toán:** lệnh LaTeX đổi sang ký hiệu (`\le` → ≤, `\frac{a}{b}` → a/b, `\sqrt{x}` → √x); số mũ / chỉ số tách
 *   thành đoạn riêng để vẽ nhỏ và lệch dòng (không dùng ký tự mũ Unicode ⇒ không lỗi font).
 * - **Dấu câu:** không có khoảng trắng trước `, . ; : ! ?` và sau `(`; có 1 khoảng trắng sau `, ; : ! ?`; gộp khoảng trắng thừa.
 * - **Code:** giữ nguyên từng ký tự, tách thành đoạn riêng (trong dòng) hoặc khối riêng (nhiều dòng).
 */
object QuizTextFormatter {

    /** 1 đoạn chữ cùng kiểu trong đoạn văn. [script]: 1 = số mũ, -1 = chỉ số dưới, 0 = thường. */
    data class Span(val text: String, val bold: Boolean = false, val code: Boolean = false, val script: Int = 0)

    sealed interface Block

    /** Đoạn văn (có thể nhiều dòng). */
    data class Paragraph(val spans: List<Span>) : Block

    /** Khối code nhiều dòng; [language] là tên ghi sau ```` ``` ```` (rỗng nếu AI không ghi). */
    data class CodeBlock(val language: String, val code: String) : Block

    /**
     * @param raw chữ gốc AI trả về
     * @param boldLabels `true` ⇒ tô đậm nhãn ngắn đầu dòng (`Đáp án:`); tắt cho lựa chọn trắc nghiệm
     */
    fun format(raw: String?, boldLabels: Boolean = true): List<Block> {
        if (raw.isNullOrBlank()) return emptyList()
        val blocks = mutableListOf<Block>()
        splitCodeFences(unescapeNewlines(raw.replace("\r\n", "\n").replace('\r', '\n'))).forEach { part ->
            if (part.isCode) {
                val code = part.text.trim('\n').trimEnd()
                if (code.isNotBlank()) blocks += CodeBlock(part.language, code)
            } else {
                splitLooseCode(part.text).forEach { piece ->
                    if (piece.isCode) {
                        blocks += CodeBlock("", piece.text)
                    } else {
                        val spans = formatProse(piece.text, boldLabels)
                        if (spans.isNotEmpty()) blocks += Paragraph(spans)
                    }
                }
            }
        }
        return blocks
    }

    /** Chữ thuần sau khi chuẩn hóa (bỏ kiểu chữ) — dùng cho test và mô tả cho trình đọc màn hình. */
    fun toPlainText(raw: String?): String = format(raw).joinToString("\n") { block ->
        when (block) {
            is Paragraph -> block.spans.joinToString("") { span ->
                when {
                    span.script > 0 -> "^" + span.text
                    span.script < 0 -> "_" + span.text
                    else -> span.text
                }
            }
            is CodeBlock -> block.code
        }
    }

    // ── Tách code ──

    private class Part(val text: String, val isCode: Boolean, val language: String = "")

    /**
     * AI đôi khi trả dấu xuống dòng dạng 2 ký tự `\n` (JSON escape 2 lần) làm khối code dính thành 1 dòng.
     * Chỉ đổi khi cả đoạn không có dòng mới thật nào VÀ có khối code ⇒ câu hỏi nhắc tới ký tự `\n` không bị đụng.
     */
    private fun unescapeNewlines(text: String): String {
        if ('\n' in text || "```" !in text || "\\n" !in text) return text
        return LITERAL_NEWLINE.replace(text, "\n")
    }

    private fun splitCodeFences(text: String): List<Part> {
        val parts = mutableListOf<Part>()
        var index = 0
        while (true) {
            val open = text.indexOf("```", index)
            if (open < 0) break
            parts += Part(text.substring(index, open), false)
            val lineEnd = text.indexOf('\n', open + 3)
            val close = text.indexOf("```", open + 3)
            val firstLine = if (lineEnd in 0 until (if (close < 0) text.length else close)) text.substring(open + 3, lineEnd).trim() else ""
            val hasLanguage = firstLine.isNotEmpty() && LANGUAGE_NAME.matches(firstLine)
            val codeStart = if (hasLanguage) lineEnd + 1 else open + 3
            val codeEnd = if (close < 0) text.length else close
            parts += Part(text.substring(codeStart, codeEnd), true, if (hasLanguage) firstLine.lowercase() else "")
            index = if (close < 0) text.length else close + 3
        }
        parts += Part(text.substring(index), false)
        return parts.filter { it.text.isNotEmpty() }
    }

    /**
     * AI quên bọc code trong ```` ``` ````: gom các dòng liền nhau "trông giống code" thành 1 khối.
     * Dòng "chắc chắn là code" (bắt đầu bằng từ khóa, kết thúc bằng `;` `{` `}`) làm mốc; dòng "có thể là code"
     * (phép gán, lời gọi hàm, dòng thụt lề, dòng trống) chỉ tính khi nằm liền với 1 dòng mốc ⇒ dòng toán
     * `y = 2x + 1` đứng riêng vẫn là câu văn.
     */
    private fun splitLooseCode(text: String): List<Part> {
        val lines = text.split('\n')
        if (lines.size < 2) return listOf(Part(text, false))
        val strong = lines.map { isCodeLine(it) }
        if (strong.none { it }) return listOf(Part(text, false))
        val weak = lines.map { maybeCodeLine(it) }
        val isCode = strong.toBooleanArray()
        for (i in 1 until lines.size) if (!isCode[i] && weak[i] && isCode[i - 1]) isCode[i] = true          // lan xuống
        for (i in lines.size - 2 downTo 0) if (!isCode[i] && weak[i] && isCode[i + 1]) isCode[i] = true     // lan lên

        val parts = mutableListOf<Part>()
        var start = 0
        while (start < lines.size) {
            var end = start
            while (end + 1 < lines.size && isCode[end + 1] == isCode[start]) end++
            val chunk = lines.subList(start, end + 1).joinToString("\n")
            if (isCode[start]) {
                val code = chunk.trim('\n').trimEnd()
                if (code.isNotBlank()) parts += Part(code, true)
            } else if (chunk.isNotBlank()) {
                parts += Part(chunk, false)
            }
            start = end + 1
        }
        return parts
    }

    /** Bỏ chuỗi / chú thích rồi mới xét ⇒ chữ tiếng Việt trong `print("Xin chào")` không làm hỏng việc nhận diện. */
    private fun bareCode(line: String): String? {
        val t = line.trim()
        if ('`' in t || t.startsWith("$")) return null
        val bare = CODE_STRING_OR_COMMENT.replace(t, "").trimEnd()
        if (VIETNAMESE_LETTER.containsMatchIn(bare) || bare.endsWith("?")) return null     // là câu văn
        return bare
    }

    private fun isCodeLine(line: String): Boolean {
        val t = line.trim()
        if (t.isEmpty()) return false
        val bare = bareCode(line) ?: return false
        return CODE_LINE_START.containsMatchIn(t) || CODE_LINE_END.containsMatchIn(bare)
    }

    private fun maybeCodeLine(line: String): Boolean {
        if (line.isBlank()) return true
        val bare = bareCode(line) ?: return false
        return line.startsWith("    ") || line.startsWith("\t") || CODE_ASSIGN_OR_CALL.matches(bare)
    }

    // ── Đoạn văn ──

    private fun formatProse(source: String, boldLabels: Boolean): List<Span> {
        // 1. Cất code trong dòng (`…`) để các bước sau không đụng vào
        val inlineCodes = mutableListOf<String>()
        var text = INLINE_CODE.replace(source) { match ->
            inlineCodes += match.groupValues[1].ifEmpty { match.groupValues[2] }.trim()
            "$CODE_OPEN${inlineCodes.size - 1}$CODE_CLOSE"
        }
        // 2. Cất chỗ trống cần điền (___) để không bị hiểu nhầm là ký hiệu đậm / chỉ số
        text = BLANK.replace(text) { "$BLANK_MARK${it.value.length}$BLANK_MARK" }

        text = convertMath(text)
        text = convertMarkdown(text, boldLabels)
        text = fixPunctuation(text)
        text = BLANK_RESTORE.replace(text) { "_".repeat(it.groupValues[1].toInt().coerceIn(3, 12)) }
        text = text.trim('\n', ' ')
        if (text.isEmpty()) return emptyList()
        return toSpans(text, inlineCodes)
    }

    /** Đổi chuỗi có ký tự đánh dấu thành danh sách đoạn cùng kiểu. */
    private fun toSpans(text: String, inlineCodes: List<String>): List<Span> {
        val spans = mutableListOf<Span>()
        val current = StringBuilder()
        var bold = 0
        var script = 0
        fun flush() {
            if (current.isNotEmpty()) spans += Span(current.toString(), bold = bold > 0, script = script)
            current.setLength(0)
        }
        var i = 0
        while (i < text.length) {
            when (val c = text[i]) {
                BOLD_OPEN -> { flush(); bold++ }
                BOLD_CLOSE -> { flush(); if (bold > 0) bold-- }
                SUP_OPEN -> { flush(); script = 1 }
                SUB_OPEN -> { flush(); script = -1 }
                SCRIPT_CLOSE -> { flush(); script = 0 }
                CODE_OPEN -> {
                    val end = text.indexOf(CODE_CLOSE, i)
                    val code = text.substring(i + 1, end).toIntOrNull()?.let { inlineCodes.getOrNull(it) }
                    flush()
                    if (!code.isNullOrEmpty()) spans += Span(code, bold = false, code = true)
                    i = end
                }
                else -> current.append(c)
            }
            i++
        }
        flush()
        return spans
    }

    // ── Markdown ──

    private fun convertMarkdown(source: String, boldLabels: Boolean): String {
        val lines = source.split('\n').map { rawLine ->
            var line = rawLine.trimEnd()
            if (HORIZONTAL_RULE.matches(line)) return@map ""
            val heading = HEADING.find(line)
            if (heading != null) {
                return@map BOLD_OPEN + stripBoldMarks(heading.groupValues[1]).trim().trimEnd('#').trim() + BOLD_CLOSE
            }
            line = BULLET.replace(line) { it.groupValues[1] + "• " }
            line = BOLD_STARS.replace(line) { BOLD_OPEN + it.groupValues[1].trim() + BOLD_CLOSE }
            line = BOLD_UNDERSCORES.replace(line) { BOLD_OPEN + it.groupValues[1].trim() + BOLD_CLOSE }
            line = ITALIC_STAR.replace(line) { it.groupValues[1] }
            line = STRAY_BOLD_MARK.replace(line, "")
            if (boldLabels && BOLD_OPEN !in line) {
                LABEL.find(line)?.let { label ->
                    if (label.groupValues[1].trim().split(' ').size <= MAX_LABEL_WORDS) {
                        line = BOLD_OPEN + label.value + BOLD_CLOSE + line.substring(label.value.length)
                    }
                }
            }
            line
        }
        return lines.joinToString("\n")
    }

    private fun stripBoldMarks(text: String) = text.replace("**", "").replace("__", "")

    // ── Toán (LaTeX → ký hiệu) ──

    private fun convertMath(source: String): String {
        var text = source
        // Công thức có dấu bao: $$…$$, \[…\], \(…\), $…$
        text = MATH_BLOCK_DOLLAR.replace(text) { mathToText(it.groupValues[1], inMath = true) }
        text = MATH_BRACKET.replace(text) { mathToText(it.groupValues[1], inMath = true) }
        text = MATH_PAREN.replace(text) { mathToText(it.groupValues[1], inMath = true) }
        text = MATH_INLINE_DOLLAR.replace(text) { mathToText(it.groupValues[1], inMath = true) }
        // Lệnh LaTeX / số mũ viết trần ngoài dấu bao
        return mathToText(text, inMath = false)
    }

    private fun mathToText(source: String, inMath: Boolean): String {
        var text = source
        if ('\\' in text) {
            text = replaceFractionsAndRoots(text)
            text = WRAPPER_COMMAND.replace(text) { it.groupValues[1] }       // lặp 2 lần cho lệnh lồng nhau
            text = WRAPPER_COMMAND.replace(text) { it.groupValues[1] }
            if (inMath) {
                // Chỉ làm trong công thức: ngoài công thức `\\`, `~`, `\n` có thể là nội dung thật (vd câu hỏi lập trình)
                text = text.replace("\\left", "").replace("\\right", "")
                text = ENVIRONMENT.replace(text, "")
                text = text.replace("\\\\", "\n")
                text = SPACING_COMMAND.replace(text, " ").replace("\\!", "")
                text = ESCAPED_CHAR.replace(text) { it.groupValues[1] }
            }
            text = SYMBOL_COMMAND.replace(text) { match -> SYMBOLS[match.groupValues[1]] ?: match.value }
        }
        text = DEGREE.replace(text, "°")
        text = SUPERSCRIPT_GROUP.replace(text) { SUP_OPEN + it.groupValues[1].trim() + SCRIPT_CLOSE }
        text = SUPERSCRIPT_SIMPLE.replace(text) { SUP_OPEN + it.groupValues[1] + SCRIPT_CLOSE }
        text = SUBSCRIPT_GROUP.replace(text) { SUB_OPEN + it.groupValues[1].trim() + SCRIPT_CLOSE }
        if (inMath) {
            text = SUBSCRIPT_SIMPLE.replace(text) { SUB_OPEN + it.groupValues[1] + SCRIPT_CLOSE }
            text = text.replace("{", "").replace("}", "")
        }
        if (inMath && '\\' in text) text = UNKNOWN_COMMAND.replace(text) { it.groupValues[1] }
        return if (inMath) MULTI_SPACE.replace(text, " ").trim() else text
    }

    /** `\frac{a}{b}` → `a/b` (thêm ngoặc khi tử / mẫu là biểu thức), `\sqrt{x}` → `√x`, `\sqrt[n]{x}` → `ⁿ√x`. */
    private fun replaceFractionsAndRoots(source: String): String {
        var text = source
        var guard = 0
        while (guard++ < MAX_NESTED) {
            val match = FRACTION_OR_ROOT.findAll(text).lastOrNull() ?: break      // từ trong ra ngoài
            var index = match.range.last + 1
            val isRoot = match.groupValues[1] == "sqrt"
            var degree = ""
            if (isRoot && index < text.length && text[index] == '[') {
                val close = text.indexOf(']', index)
                if (close > 0) { degree = text.substring(index + 1, close); index = close + 1 }
            }
            val first = readGroup(text, index) ?: break
            val replacement: String
            val end: Int
            if (isRoot) {
                val prefix = if (degree.isBlank()) "" else SUP_OPEN + degree.trim() + SCRIPT_CLOSE
                replacement = prefix + "√" + wrapIfNeeded(first.first)
                end = first.second
            } else {
                val second = readGroup(text, first.second) ?: break
                replacement = wrapIfNeeded(first.first) + "/" + wrapIfNeeded(second.first)
                end = second.second
            }
            text = text.substring(0, match.range.first) + replacement + text.substring(end)
        }
        return text
    }

    /** Đọc 1 nhóm `{…}` (hoặc 1 ký tự nếu không có ngoặc) bắt đầu từ [start]; trả (nội dung, vị trí sau nhóm). */
    private fun readGroup(text: String, start: Int): Pair<String, Int>? {
        var index = start
        while (index < text.length && text[index] == ' ') index++
        if (index >= text.length) return null
        if (text[index] != '{') return text[index].toString() to index + 1
        var depth = 0
        for (i in index until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> { depth--; if (depth == 0) return text.substring(index + 1, i).trim() to i + 1 }
            }
        }
        return null
    }

    private fun wrapIfNeeded(expression: String): String =
        if (SIMPLE_TERM.matches(expression) || (expression.startsWith("(") && expression.endsWith(")"))) expression else "($expression)"

    // ── Dấu câu ──

    private fun fixPunctuation(source: String): String {
        var text = MULTI_SPACE.replace(source, " ")
        text = SPACE_BEFORE_PUNCTUATION.replace(text) { it.groupValues[1] }
        text = SPACE_BEFORE_COLON.replace(text, ":")
        text = SPACE_BEFORE_PERIOD.replace(text, ".")
        text = SPACE_AFTER_OPEN_BRACKET.replace(text) { it.groupValues[1] }
        text = SPACE_BEFORE_CLOSE_BRACKET.replace(text) { it.groupValues[1] }
        text = MISSING_SPACE_AFTER_PUNCTUATION.replace(text) { it.value + " " }
        text = MISSING_SPACE_AFTER_COLON.replace(text, ": ")
        text = TIGHT_EQUALS.replace(text, " = ")
        text = DOUBLED_PUNCTUATION.replace(text) { it.groupValues[1] }
        text = text.split('\n').joinToString("\n") { it.trimEnd() }
        return MANY_BLANK_LINES.replace(text, "\n\n")
    }

    // ── Ký tự đánh dấu nội bộ (vùng Private Use của Unicode, không bao giờ có trong chữ thật) ──

    private const val CODE_OPEN = '\uE000'
    private const val CODE_CLOSE = '\uE001'
    private const val BOLD_OPEN = '\uE002'
    private const val BOLD_CLOSE = '\uE003'
    private const val SUP_OPEN = '\uE004'
    private const val SUB_OPEN = '\uE005'
    private const val SCRIPT_CLOSE = '\uE006'
    private const val BLANK_MARK = '\uE007'

    private const val MAX_LABEL_WORDS = 4
    private const val MAX_NESTED = 40

    private val LITERAL_NEWLINE = Regex("""(?<!\\)\\n(?!(?:eq|e|u|abla|otin|ot|eg|i|mid|leq|geq|parallel|ewline)(?![a-zA-Z]))""")
    private val LANGUAGE_NAME = Regex("""[A-Za-z][A-Za-z0-9+#.\-]{0,14}""")
    private val INLINE_CODE = Regex("""``([^`\n]+)``|`([^`\n]+)`""")
    private val BLANK = Regex("""_{3,}""")
    private val BLANK_RESTORE = Regex("""$BLANK_MARK(\d+)$BLANK_MARK""")

    private val VIETNAMESE_LETTER = Regex("""[à-ỹÀ-ỸđĐ]""")
    private val CODE_STRING_OR_COMMENT = Regex(""""[^"]*"|'[^']*'|//.*$|#(?!include|define).*$|/\*.*?\*/""")
    private val CODE_LINE_START = Regex(
        """^(?:def |class \w+|import [\w.*]+;?$|from [\w.]+ import |for \(|for \w+ in .+:$|if \(.+\)|if .+:$|elif .+:$|else:$|else \{|while \(|while .+:$|""" +
            """return\b|print\(|printf\(|System\.out\.|console\.log\(|#include|using namespace|public |private |protected |static |function \w*\(|""" +
            """(?:var|let|const|val|int|long|float|double|char|bool|boolean|String|string|void|auto) \w+\s*[=;(\[]|fun \w+\(|""" +
            """SELECT .+ FROM|INSERT INTO|UPDATE \w+ SET|CREATE TABLE|<\/?[a-z][a-z0-9]*[\s>\/]|[}\])]+;?$)"""
    )
    private val CODE_LINE_END = Regex("""(?:;|\{|\}|\):)$""")
    private val CODE_ASSIGN_OR_CALL = Regex("""[A-Za-z_][\w.\[\]]*\s*[+\-*/%]?=\s*[^=\s].*|[A-Za-z_][\w.]*\(.*\)""")

    private val HORIZONTAL_RULE = Regex("""\s*(?:-{3,}|\*{3,}|={3,})\s*""")
    private val HEADING = Regex("""^\s*#{1,6}\s+(.+)$""")
    private val BULLET = Regex("""^(\s*)[-*•]\s+(?=\S)""")
    private val BOLD_STARS = Regex("""\*\*(?=\S)(.+?)(?<=\S)\*\*""")
    private val BOLD_UNDERSCORES = Regex("""(?<![\w_])__(?=[^\s_])(.+?)(?<=[^\s_])__(?![\w_])""")
    private val STRAY_BOLD_MARK = Regex("""^\s*\*\*|\*\*\s*$""")
    private val ITALIC_STAR = Regex("""(?<![\w*])\*(\p{L}[^*\n]*?)\*(?![\w*])""")
    private val LABEL = Regex("""^\s*(?:• )?(\p{Lu}[\p{L}\p{N} ]{1,28}):(?= \S|$)""")

    private val MATH_BLOCK_DOLLAR = Regex("""\$\$(.+?)\$\$""", RegexOption.DOT_MATCHES_ALL)
    private val MATH_BRACKET = Regex("""\\\[(.+?)\\]""", RegexOption.DOT_MATCHES_ALL)
    private val MATH_PAREN = Regex("""\\\((.+?)\\\)""", RegexOption.DOT_MATCHES_ALL)
    private val MATH_INLINE_DOLLAR = Regex("""(?<![\\$])\$(?=[^\s$])([^$\n]*?)(?<=[^\s$\\])\$(?![\d$])""")

    private val FRACTION_OR_ROOT = Regex("""\\[dtc]?(frac|sqrt)(?![a-zA-Z])""")
    private val WRAPPER_COMMAND = Regex(
        """\\(?:text|textbf|textit|textrm|mathrm|mathbf|mathit|mathsf|mathbb|mathcal|operatorname|boldsymbol|vec|overline|bar|hat|underline|displaystyle)\s*\{([^{}]*)\}"""
    )
    private val ENVIRONMENT = Regex("""\\(?:begin|end)\{[^}]*\}""")
    private val SPACING_COMMAND = Regex("""\\(?:[,;: ]|q?quad(?![a-zA-Z]))|~""")
    private val SYMBOL_COMMAND = Regex("""\\([a-zA-Z]+)""")
    private val ESCAPED_CHAR = Regex("""\\([%$#&_{}])""")
    private val UNKNOWN_COMMAND = Regex("""\\([a-zA-Z]+)""")
    private val DEGREE = Regex("""\^\s*\{?\s*(?:\\circ(?![a-zA-Z])|∘)\s*\}?""")
    private val SUPERSCRIPT_GROUP = Regex("""\^\s*\{([^{}]*)\}""")
    private val SUPERSCRIPT_SIMPLE = Regex("""\^(-?\d+|[A-Za-z]\b|[∘∞])""")
    private val SUBSCRIPT_GROUP = Regex("""_\s*\{([^{}]*)\}""")
    private val SUBSCRIPT_SIMPLE = Regex("""_(\d+|[A-Za-z]\b)""")
    private val SIMPLE_TERM = Regex("""[\p{L}\p{N}.,√π∞%°]+""")
    private val MULTI_SPACE = Regex("""[ \t\u00A0]{2,}|[\t\u00A0]""")

    private val SPACE_BEFORE_PUNCTUATION = Regex(""" +([,;…]|[!?](?![=.:]))""")
    private val SPACE_BEFORE_COLON = Regex("""(?<=\p{L}{2}) +:(?=\s|$)""", RegexOption.MULTILINE)
    private val SPACE_BEFORE_PERIOD = Regex("""(?<=[\p{L}\p{N})\]"”$BLANK_MARK]) +\.(?=\s|$)""", RegexOption.MULTILINE)
    private val SPACE_AFTER_OPEN_BRACKET = Regex("""([(\[]) +""")
    private val SPACE_BEFORE_CLOSE_BRACKET = Regex(""" +([)\]])""")
    private val MISSING_SPACE_AFTER_PUNCTUATION = Regex("""(?<=[\p{L}\p{N})\]])[,;!?](?=\p{L})""")
    private val MISSING_SPACE_AFTER_COLON = Regex("""(?<=\p{L}{2}):(?=\p{L})""")
    private val TIGHT_EQUALS = Regex("""(?<=[\p{L}\p{N})\]$SCRIPT_CLOSE])=(?=[\p{L}\p{N}(\-−√])""")
    private val DOUBLED_PUNCTUATION = Regex("""([,;])\1+""")
    private val MANY_BLANK_LINES = Regex("""\n{3,}""")

    private val SYMBOLS = mapOf(
        "times" to "×", "cdot" to "·", "div" to "÷", "pm" to "±", "mp" to "∓", "ast" to "*", "star" to "⋆",
        "le" to "≤", "leq" to "≤", "leqslant" to "≤", "ge" to "≥", "geq" to "≥", "geqslant" to "≥",
        "ne" to "≠", "neq" to "≠", "approx" to "≈", "equiv" to "≡", "sim" to "∼", "simeq" to "≃", "cong" to "≅", "propto" to "∝",
        "lt" to "<", "gt" to ">", "ll" to "≪", "gg" to "≫",
        "infty" to "∞", "partial" to "∂", "nabla" to "∇", "degree" to "°", "circ" to "∘", "prime" to "′", "angle" to "∠",
        "triangle" to "△", "perp" to "⊥", "parallel" to "∥", "mid" to "|",
        "in" to "∈", "notin" to "∉", "ni" to "∋", "subset" to "⊂", "subseteq" to "⊆", "supset" to "⊃", "supseteq" to "⊇",
        "cup" to "∪", "cap" to "∩", "emptyset" to "∅", "varnothing" to "∅", "setminus" to "∖",
        "forall" to "∀", "exists" to "∃", "neg" to "¬", "land" to "∧", "wedge" to "∧", "lor" to "∨", "vee" to "∨",
        "to" to "→", "rightarrow" to "→", "longrightarrow" to "→", "leftarrow" to "←", "leftrightarrow" to "↔",
        "Rightarrow" to "⇒", "Longrightarrow" to "⇒", "implies" to "⇒", "Leftarrow" to "⇐",
        "Leftrightarrow" to "⇔", "iff" to "⇔", "mapsto" to "↦", "uparrow" to "↑", "downarrow" to "↓",
        "sum" to "∑", "prod" to "∏", "int" to "∫", "iint" to "∬", "oint" to "∮",
        "ldots" to "…", "cdots" to "⋯", "dots" to "…", "vdots" to "⋮",
        "langle" to "⟨", "rangle" to "⟩", "lfloor" to "⌊", "rfloor" to "⌋", "lceil" to "⌈", "rceil" to "⌉",
        "lbrace" to "{", "rbrace" to "}", "backslash" to "\\", "newline" to "\n",
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "varepsilon" to "ε", "zeta" to "ζ",
        "eta" to "η", "theta" to "θ", "vartheta" to "ϑ", "iota" to "ι", "kappa" to "κ", "lambda" to "λ", "mu" to "μ", "nu" to "ν",
        "xi" to "ξ", "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ", "upsilon" to "υ", "phi" to "φ", "varphi" to "φ",
        "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ", "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ",
        "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
        "sin" to "sin", "cos" to "cos", "tan" to "tan", "cot" to "cot", "log" to "log", "ln" to "ln", "lim" to "lim",
        "max" to "max", "min" to "min", "exp" to "exp", "mod" to "mod", "bmod" to "mod", "gcd" to "gcd", "det" to "det"
    )
}
