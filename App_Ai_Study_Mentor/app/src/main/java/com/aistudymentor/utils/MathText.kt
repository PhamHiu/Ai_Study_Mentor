package com.aistudymentor.utils

/**
 * Đổi công thức LaTeX trong câu trả lời AI (`$\frac{1}{2}$`, `$x_{1,2}$`, `\sqrt{\Delta}`…) thành chữ
 * đọc được ngay trên TextView (`1/2`, `x₁,₂`, `√Δ`) — không cần thư viện render và chạy offline.
 *
 * Hàm thuần, không phụ thuộc Android ⇒ kiểm thử được trên JVM.
 */
object MathText {

    private val MATH_SEGMENT = Regex(
        "\\$\\$(.+?)\\$\\$|\\$(?!\\s)([^$\\n]+?)(?<!\\s)\\$|\\\\\\((.+?)\\\\\\)|\\\\\\[(.+?)\\\\\\]",
        RegexOption.DOT_MATCHES_ALL
    )

    private val SYMBOLS = mapOf(
        "Delta" to "Δ", "delta" to "δ", "alpha" to "α", "beta" to "β", "gamma" to "γ", "Gamma" to "Γ",
        "theta" to "θ", "Theta" to "Θ", "pi" to "π", "lambda" to "λ", "mu" to "μ", "sigma" to "σ",
        "Sigma" to "Σ", "omega" to "ω", "Omega" to "Ω", "phi" to "φ", "varphi" to "φ", "epsilon" to "ε",
        "varepsilon" to "ε", "rho" to "ρ", "tau" to "τ", "eta" to "η", "kappa" to "κ", "nu" to "ν",
        "cdot" to "·", "times" to "×", "div" to "÷", "pm" to "±", "mp" to "∓", "ast" to "∗",
        "leq" to "≤", "le" to "≤", "geq" to "≥", "ge" to "≥", "neq" to "≠", "ne" to "≠", "approx" to "≈",
        "equiv" to "≡", "sim" to "∼", "propto" to "∝", "infty" to "∞", "to" to "→", "rightarrow" to "→",
        "leftarrow" to "←", "Rightarrow" to "⇒", "Leftarrow" to "⇐", "Leftrightarrow" to "⇔",
        "leftrightarrow" to "↔", "implies" to "⇒", "iff" to "⇔", "in" to "∈", "notin" to "∉",
        "subset" to "⊂", "subseteq" to "⊆", "supset" to "⊃", "cup" to "∪", "cap" to "∩",
        "emptyset" to "∅", "varnothing" to "∅", "forall" to "∀", "exists" to "∃", "neg" to "¬",
        "land" to "∧", "lor" to "∨", "sum" to "∑", "prod" to "∏", "int" to "∫", "partial" to "∂",
        "nabla" to "∇", "circ" to "∘", "degree" to "°", "angle" to "∠", "perp" to "⊥", "parallel" to "∥",
        "triangle" to "△", "ldots" to "…", "dots" to "…", "cdots" to "⋯", "therefore" to "∴",
        "because" to "∵", "prime" to "′", "hbar" to "ħ", "ell" to "ℓ",
        "mathbb{R}" to "ℝ"
    )

    /** Tên hàm giữ nguyên chữ, chỉ bỏ dấu `\`. */
    private val WORD_COMMANDS = setOf(
        "sin", "cos", "tan", "cot", "sec", "csc", "log", "ln", "lg", "lim", "max", "min", "exp",
        "arcsin", "arccos", "arctan", "sinh", "cosh", "tanh", "det", "gcd", "deg", "ker", "dim"
    )

    /** Lệnh bọc chữ — chỉ lấy nội dung trong `{}`. */
    private val WRAPPERS = setOf(
        "text", "mathrm", "mathbf", "mathit", "textbf", "textit", "mathcal", "operatorname",
        "boldsymbol", "bf", "rm", "overline", "underline", "bar", "hat", "vec", "mbox"
    )

    private val SUPERSCRIPT = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴', '5' to '⁵', '6' to '⁶', '7' to '⁷',
        '8' to '⁸', '9' to '⁹', '+' to '⁺', '-' to '⁻', '−' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
        'n' to 'ⁿ', 'i' to 'ⁱ'
    )

    private val SUBSCRIPT = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄', '5' to '₅', '6' to '₆', '7' to '₇',
        '8' to '₈', '9' to '₉', '+' to '₊', '-' to '₋', '−' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
        'a' to 'ₐ', 'e' to 'ₑ', 'o' to 'ₒ', 'x' to 'ₓ', 'h' to 'ₕ', 'k' to 'ₖ', 'l' to 'ₗ', 'm' to 'ₘ',
        'n' to 'ₙ', 'p' to 'ₚ', 's' to 'ₛ', 't' to 'ₜ', 'i' to 'ᵢ', 'j' to 'ⱼ', 'r' to 'ᵣ', 'u' to 'ᵤ', 'v' to 'ᵥ'
    )

    private val SIMPLE_OPERAND = Regex("^[\\p{L}\\p{N}.,√ΔπΣ²³¹⁰-⁹₀-₉]+$")

    /** Đổi mọi công thức trong [raw]; chữ ngoài công thức giữ nguyên (chỉ xử lý lệnh `\...` còn sót). */
    fun toReadable(raw: String): String {
        if (raw.isEmpty() || (!raw.contains('\\') && !raw.contains('$') && !raw.contains('^') && !raw.contains('_'))) {
            return raw
        }
        val replaced = MATH_SEGMENT.replace(raw) { m ->
            val inner = m.groups[1]?.value ?: m.groups[2]?.value ?: m.groups[3]?.value ?: m.groups[4]?.value.orEmpty()
            convert(inner.trim())
        }
        // Lệnh `\...` nằm ngoài dấu $ (AI quên bọc): vẫn đổi cho đẹp.
        return if (replaced.contains('\\')) convert(replaced) else replaced
    }

    private fun convert(src: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < src.length) {
            val c = src[i]
            when {
                c == '\\' -> i = handleCommand(src, i, out)
                c == '^' || c == '_' -> {
                    val (arg, next) = readArgument(src, i + 1)
                    out.append(script(convert(arg), c == '^'))
                    i = next
                }
                c == '{' || c == '}' -> i++
                c == '~' -> { out.append(' '); i++ }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString()
    }

    private fun handleCommand(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 1
        if (i >= src.length) return i
        val first = src[i]
        if (!first.isLetter()) {
            when (first) {
                ',', ';', ':', '!', ' ' -> out.append(' ')
                '{', '}', '%', '$', '#', '&', '_' -> out.append(first)
                '\\' -> out.append(' ')
                '|' -> out.append('‖')
                else -> out.append(first)
            }
            return i + 1
        }
        val nameStart = i
        while (i < src.length && src[i].isLetter()) i++
        val name = src.substring(nameStart, i)
        when {
            name == "frac" || name == "dfrac" || name == "tfrac" -> {
                val (a, n1) = readArgument(src, skipSpaces(src, i))
                val (b, n2) = readArgument(src, skipSpaces(src, n1))
                out.append(wrap(convert(a))).append('/').append(wrap(convert(b)))
                return n2
            }
            name == "sqrt" -> {
                var j = skipSpaces(src, i)
                var index = ""
                if (j < src.length && src[j] == '[') {
                    val close = src.indexOf(']', j)
                    if (close > j) { index = convert(src.substring(j + 1, close)); j = close + 1 }
                }
                val (a, n) = readArgument(src, skipSpaces(src, j))
                val body = convert(a)
                if (index.isNotEmpty()) out.append(script(index, true))
                out.append('√').append(if (SIMPLE_OPERAND.matches(body)) body else "($body)")
                return n
            }
            name == "left" || name == "right" || name == "big" || name == "Big" || name == "bigg" ||
                name == "displaystyle" || name == "limits" || name == "quad" || name == "qquad" -> {
                if (name == "quad" || name == "qquad") out.append(' ')
                // `\left(` / `\right.`: bỏ lệnh, ký tự đi sau giữ nguyên (trừ dấu chấm vô hình).
                if ((name == "left" || name == "right") && i < src.length && src[i] == '.') return i + 1
                return i
            }
            name in WRAPPERS -> {
                val (a, n) = readArgument(src, skipSpaces(src, i))
                out.append(convert(a))
                return n
            }
            name == "mathbb" -> {
                val (a, n) = readArgument(src, skipSpaces(src, i))
                out.append(
                    when (a) { "R" -> "ℝ"; "N" -> "ℕ"; "Z" -> "ℤ"; "Q" -> "ℚ"; "C" -> "ℂ"; else -> a }
                )
                return n
            }
            name in WORD_COMMANDS -> { out.append(name); return i }
            SYMBOLS.containsKey(name) -> { out.append(SYMBOLS.getValue(name)); return i }
            else -> { out.append(name); return i }
        }
    }

    /** Đọc 1 đối số: `{...}` (khớp ngoặc lồng nhau) hoặc 1 ký tự / 1 lệnh. Trả về (nội dung, vị trí kế tiếp). */
    private fun readArgument(src: String, from: Int): Pair<String, Int> {
        if (from >= src.length) return "" to from
        if (src[from] == '{') {
            var depth = 0
            var j = from
            while (j < src.length) {
                if (src[j] == '{') depth++
                else if (src[j] == '}') {
                    depth--
                    if (depth == 0) return src.substring(from + 1, j) to j + 1
                }
                j++
            }
            return src.substring(from + 1) to src.length
        }
        if (src[from] == '\\') {
            var j = from + 1
            while (j < src.length && src[j].isLetter()) j++
            if (j == from + 1 && j < src.length) j++
            return src.substring(from, j) to j
        }
        return src[from].toString() to from + 1
    }

    private fun skipSpaces(src: String, from: Int): Int {
        var i = from
        while (i < src.length && src[i] == ' ') i++
        return i
    }

    private fun wrap(s: String): String = if (SIMPLE_OPERAND.matches(s)) s else "($s)"

    private fun script(body: String, superscript: Boolean): String {
        if (body.isEmpty()) return ""
        val map = if (superscript) SUPERSCRIPT else SUBSCRIPT
        if (body.all { map.containsKey(it) }) return body.map { map.getValue(it) }.joinToString("")
        return (if (superscript) "^" else "_") + (if (body.length == 1) body else "($body)")
    }
}
