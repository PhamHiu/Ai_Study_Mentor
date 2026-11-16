package com.aistudymentor.utils

/**
 * Tách 1 đoạn code thành các phần để tô màu (từ khóa, chuỗi, chú thích, số, tên hàm, kiểu dữ liệu). Chủ: C.
 *
 * Bộ tách đơn giản dùng chung cho các ngôn ngữ hay gặp trong câu hỏi (Python, Java, Kotlin, C / C++, C#,
 * JavaScript, SQL, HTML) — đủ để người học phân biệt các phần, không nhằm đúng tuyệt đối từng ngôn ngữ.
 * Hàm thuần (không dùng Android) ⇒ test được bằng JUnit; màu do `ui/game/QuizTextRenderer` gán.
 */
object CodeHighlighter {

    enum class Kind { KEYWORD, STRING, COMMENT, NUMBER, FUNCTION, TYPE }

    /** Phần `[start, end)` của code thuộc loại [kind]. Phần không có trong danh sách là chữ thường. */
    data class Token(val start: Int, val end: Int, val kind: Kind)

    /**
     * @param language tên ghi sau ```` ``` ```` (vd `python`); rỗng ⇒ tự đoán theo nội dung
     */
    fun highlight(code: String, language: String = ""): List<Token> {
        val tokens = mutableListOf<Token>()
        val lang = language.lowercase().ifBlank { guessLanguage(code) }
        val hashIsComment = lang in HASH_COMMENT_LANGUAGES
        val slashIsComment = lang !in NO_SLASH_COMMENT_LANGUAGES
        val dashIsComment = lang == "sql"
        val sql = lang == "sql"
        var i = 0
        val n = code.length
        while (i < n) {
            val c = code[i]
            when {
                // Chú thích
                slashIsComment && code.startsWith("//", i) -> i = add(tokens, i, lineEnd(code, i), Kind.COMMENT)
                slashIsComment && code.startsWith("/*", i) -> i = add(tokens, i, blockEnd(code, i + 2, "*/"), Kind.COMMENT)
                code.startsWith("<!--", i) -> i = add(tokens, i, blockEnd(code, i + 4, "-->"), Kind.COMMENT)
                dashIsComment && code.startsWith("--", i) -> i = add(tokens, i, lineEnd(code, i), Kind.COMMENT)
                c == '#' && hashIsComment -> i = add(tokens, i, lineEnd(code, i), Kind.COMMENT)
                // Chỉ thị tiền xử lý của C / C++: #include, #define…
                c == '#' -> {
                    var end = i + 1
                    while (end < n && code[end].isLetter()) end++
                    i = add(tokens, i, end, Kind.KEYWORD)
                }
                // Chuỗi
                code.startsWith("\"\"\"", i) -> i = add(tokens, i, blockEnd(code, i + 3, "\"\"\""), Kind.STRING)
                code.startsWith("'''", i) -> i = add(tokens, i, blockEnd(code, i + 3, "'''"), Kind.STRING)
                c == '"' || c == '\'' || c == '`' -> i = add(tokens, i, stringEnd(code, i), Kind.STRING)
                // Số
                c.isDigit() && (i == 0 || !isWordChar(code[i - 1])) -> {
                    var end = i + 1
                    while (end < n && (code[end].isLetterOrDigit() || code[end] == '.' || code[end] == '_')) end++
                    if (code[end - 1] == '.') end--
                    i = add(tokens, i, end, Kind.NUMBER)
                }
                // Từ: từ khóa / hằng / tên hàm / kiểu dữ liệu
                c.isLetter() || c == '_' || c == '@' -> {
                    var end = i + 1
                    while (end < n && isWordChar(code[end])) end++
                    val word = code.substring(i, end)
                    val kind = when {
                        c == '@' -> Kind.KEYWORD                                    // annotation / decorator
                        word in LITERALS -> Kind.NUMBER
                        word in KEYWORDS || (sql && word.uppercase() in SQL_KEYWORDS) -> Kind.KEYWORD
                        word in SQL_KEYWORDS && word.length > 2 -> Kind.KEYWORD     // SELECT, FROM… viết hoa ở mọi ngôn ngữ
                        nextNonSpace(code, end) == '(' -> Kind.FUNCTION
                        word.length > 1 && word[0].isUpperCase() && word.any { it.isLowerCase() } -> Kind.TYPE
                        else -> null
                    }
                    if (kind != null) tokens += Token(i, end, kind)
                    i = end
                }
                else -> i++
            }
        }
        return tokens
    }

    private fun add(tokens: MutableList<Token>, start: Int, end: Int, kind: Kind): Int {
        tokens += Token(start, end, kind)
        return end
    }

    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '_'

    private fun lineEnd(code: String, from: Int): Int = code.indexOf('\n', from).let { if (it < 0) code.length else it }

    private fun blockEnd(code: String, from: Int, close: String): Int =
        code.indexOf(close, from).let { if (it < 0) code.length else it + close.length }

    /** Vị trí ngay sau dấu đóng chuỗi; chuỗi 1 dòng không đóng ⇒ dừng ở cuối dòng. */
    private fun stringEnd(code: String, start: Int): Int {
        val quote = code[start]
        var i = start + 1
        while (i < code.length) {
            when (code[i]) {
                '\\' -> i++
                quote -> return i + 1
                '\n' -> if (quote != '`') return i
            }
            i++
        }
        return code.length
    }

    private fun nextNonSpace(code: String, from: Int): Char? {
        var i = from
        while (i < code.length && code[i] == ' ') i++
        return code.getOrNull(i)
    }

    private fun guessLanguage(code: String): String = when {
        PYTHON_HINT.containsMatchIn(code) && !code.contains(';') && !code.contains('{') -> "python"
        C_PREPROCESSOR_HINT.containsMatchIn(code) -> "c"
        SQL_HINT.containsMatchIn(code) -> "sql"
        code.contains(';') || code.contains('{') -> "c-like"
        HASH_COMMENT_HINT.containsMatchIn(code) -> "python"
        else -> ""
    }

    private val HASH_COMMENT_LANGUAGES = setOf("python", "py", "python3", "ruby", "rb", "bash", "sh", "shell", "r", "yaml", "yml", "perl", "php")
    private val NO_SLASH_COMMENT_LANGUAGES = setOf("python", "py", "python3", "ruby", "rb", "bash", "sh", "shell", "r", "yaml", "yml", "sql", "html", "xml")

    private val PYTHON_HINT = Regex("""(?m)^\s*(?:def \w+\(|elif |print\(|import \w+$|from \w+ import |for \w+ in .+:$|if .+:$|while .+:$|class \w+.*:$)""")
    private val C_PREPROCESSOR_HINT = Regex("""(?m)^\s*#\s*(?:include|define|ifdef|ifndef|endif|pragma)\b""")
    private val SQL_HINT = Regex("""(?i)\b(?:select\s.+\sfrom|insert\s+into|update\s+\w+\s+set|create\s+table|delete\s+from)\b""")
    private val HASH_COMMENT_HINT = Regex("""(?m)^\s*#\s""")

    private val LITERALS = setOf("true", "false", "null", "None", "True", "False", "nil", "undefined", "NaN", "nullptr", "NULL")

    private val KEYWORDS = setOf(
        // Python
        "def", "class", "if", "elif", "else", "for", "while", "in", "not", "and", "or", "is", "return", "import", "from", "as",
        "pass", "break", "continue", "lambda", "try", "except", "finally", "raise", "with", "yield", "global", "nonlocal",
        "assert", "del", "async", "await",
        // Java / Kotlin / C# / C / C++
        "public", "private", "protected", "internal", "static", "final", "abstract", "void", "int", "long", "short", "byte",
        "float", "double", "char", "boolean", "bool", "var", "val", "fun", "new", "this", "super", "extends",
        "implements", "interface", "enum", "package", "throw", "throws", "catch", "switch", "case", "default", "do",
        "when", "companion", "override", "sealed", "suspend", "const", "struct", "union", "typedef",
        "unsigned", "signed", "sizeof", "namespace", "using", "template", "virtual", "auto", "goto", "extern", "volatile",
        "instanceof", "synchronized", "native", "transient", "readonly", "ref", "foreach",
        // JavaScript / TypeScript
        "function", "let", "typeof", "export", "delete", "constructor"
    )

    private val SQL_KEYWORDS = setOf(
        "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE", "CREATE", "TABLE", "DROP", "ALTER",
        "JOIN", "INNER", "LEFT", "RIGHT", "OUTER", "ON", "GROUP", "BY", "ORDER", "HAVING", "AS", "AND", "OR", "NOT", "NULL",
        "DISTINCT", "COUNT", "SUM", "AVG", "MIN", "MAX", "LIMIT", "PRIMARY", "KEY", "FOREIGN", "REFERENCES", "INDEX",
        "UNION", "ALL", "LIKE", "IN", "BETWEEN", "IS", "ASC", "DESC", "INT", "VARCHAR", "DATE", "DEFAULT", "UNIQUE"
    )
}
