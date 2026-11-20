package com.aistudymentor.utils.mathplot

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Tính biểu thức một biến `x` do AI trả về (vd `x^2 - 2x + 1`). Phân tích một lần thành cây, sau đó
 * gọi [valueAt] cho từng x. Hỗ trợ + - * / ^, dấu trừ đơn, ngoặc, nhân ngầm (`2x`, `x(x+1)`),
 * hằng `pi`/`e` và các hàm sin, cos, tan, sqrt, abs, ln, log, exp. Biểu thức sai cú pháp ⇒ ném [IllegalArgumentException].
 */
class ExpressionEvaluator(expression: String) {

    private val node: Node = Parser(tokenize(expression)).parseAndFinish()

    fun valueAt(x: Double): Double = node.eval(x)

    // ── Cây biểu thức ────────────────────────────────────────────────────
    private sealed interface Node { fun eval(x: Double): Double }
    private class Num(val v: Double) : Node { override fun eval(x: Double) = v }
    private object Var : Node { override fun eval(x: Double) = x }
    private class Unary(val arg: Node) : Node { override fun eval(x: Double) = -arg.eval(x) }
    private class Bin(val op: Char, val l: Node, val r: Node) : Node {
        override fun eval(x: Double): Double {
            val a = l.eval(x); val b = r.eval(x)
            return when (op) {
                '+' -> a + b; '-' -> a - b; '*' -> a * b; '/' -> a / b
                '^' -> Math.pow(a, b)
                else -> error("op $op")
            }
        }
    }
    private class Func(val name: String, val arg: Node) : Node {
        override fun eval(x: Double): Double {
            val a = arg.eval(x)
            return when (name) {
                "sin" -> sin(a); "cos" -> cos(a); "tan" -> tan(a)
                "sqrt" -> sqrt(a); "abs" -> abs(a)
                "ln" -> ln(a); "log" -> log10(a); "exp" -> exp(a)
                else -> throw IllegalArgumentException("Hàm không hỗ trợ: $name")
            }
        }
    }

    // ── Tách token (có chèn nhân ngầm) ───────────────────────────────────
    private sealed interface Tok
    private class TNum(val v: Double) : Tok
    private class TIdent(val s: String) : Tok
    private class TOp(val c: Char) : Tok
    private object TL : Tok
    private object TR : Tok

    private fun tokenize(raw: String): List<Tok> {
        val s = raw.trim().replace(",", ".").replace("−", "-").replace("×", "*").replace("÷", "/")
            .replace("²", "^2").replace("³", "^3")
        val out = ArrayList<Tok>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || c == '.' -> {
                    val start = i
                    while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                    out += TNum(s.substring(start, i).toDoubleOrNull()
                        ?: throw IllegalArgumentException("Số sai: ${s.substring(start, i)}"))
                }
                c.isLetter() -> {
                    val start = i
                    while (i < s.length && s[i].isLetter()) i++
                    out += TIdent(s.substring(start, i).lowercase())
                }
                c in "+-*/^" -> { out += TOp(c); i++ }
                c == '(' -> { out += TL; i++ }
                c == ')' -> { out += TR; i++ }
                else -> throw IllegalArgumentException("Ký tự lạ: '$c'")
            }
        }
        return insertImplicitMultiply(out)
    }

    /** `2x`, `x(x+1)`, `2(x+1)`, `)(`… ⇒ chèn dấu `*`. */
    private fun insertImplicitMultiply(tokens: List<Tok>): List<Tok> {
        val out = ArrayList<Tok>(tokens.size)
        for ((idx, t) in tokens.withIndex()) {
            if (idx > 0) {
                val prev = tokens[idx - 1]
                val endsValue = prev is TNum || prev is TR || (prev is TIdent && !isFunctionName(prev.s))
                val startsValue = t is TNum || t is TL || t is TIdent
                if (endsValue && startsValue) out += TOp('*')
            }
            out += t
        }
        return out
    }

    private fun isFunctionName(s: String) =
        s in setOf("sin", "cos", "tan", "sqrt", "abs", "ln", "log", "exp")

    // ── Đệ quy xuống: + - | * / | ^ (phải) | đơn | nguyên tử ─────────────
    private inner class Parser(private val toks: List<Tok>) {
        private var pos = 0
        private fun peek() = toks.getOrNull(pos)
        private fun next() = toks[pos++]

        fun parseAndFinish(): Node {
            if (toks.isEmpty()) throw IllegalArgumentException("Biểu thức rỗng")
            val n = parseExpr()
            if (pos != toks.size) throw IllegalArgumentException("Thừa ký hiệu ở cuối biểu thức")
            return n
        }

        private fun parseExpr(): Node {
            var left = parseTerm()
            while (true) {
                val t = peek()
                if (t is TOp && (t.c == '+' || t.c == '-')) { next(); left = Bin(t.c, left, parseTerm()) }
                else return left
            }
        }
        private fun parseTerm(): Node {
            var left = parseUnary()
            while (true) {
                val t = peek()
                if (t is TOp && (t.c == '*' || t.c == '/')) { next(); left = Bin(t.c, left, parseUnary()) }
                else return left
            }
        }
        private fun parseUnary(): Node {
            val t = peek()
            if (t is TOp && t.c == '-') { next(); return Unary(parseUnary()) }
            if (t is TOp && t.c == '+') { next(); return parseUnary() }
            return parsePower()
        }
        private fun parsePower(): Node {
            val base = parseAtom()
            val t = peek()
            if (t is TOp && t.c == '^') { next(); return Bin('^', base, parseUnary()) }
            return base
        }
        private fun parseAtom(): Node {
            when (val t = peek() ?: throw IllegalArgumentException("Thiếu toán hạng")) {
                is TNum -> { next(); return Num(t.v) }
                is TL -> { next(); val n = parseExpr(); expect(TR); return n }
                is TIdent -> {
                    next()
                    return when {
                        t.s == "x" -> Var
                        t.s == "pi" -> Num(Math.PI)
                        t.s == "e" -> Num(Math.E)
                        isFunctionName(t.s) -> { expect(TL); val arg = parseExpr(); expect(TR); Func(t.s, arg) }
                        else -> throw IllegalArgumentException("Tên không hiểu: ${t.s}")
                    }
                }
                else -> throw IllegalArgumentException("Toán hạng sai")
            }
        }
        private fun expect(want: Tok) {
            val t = peek()
            val ok = (want is TR && t is TR) || (want is TL && t is TL)
            if (!ok) throw IllegalArgumentException("Thiếu dấu ngoặc")
            next()
        }
    }
}
