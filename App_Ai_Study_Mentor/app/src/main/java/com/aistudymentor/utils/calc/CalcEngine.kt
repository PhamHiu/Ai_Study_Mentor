package com.aistudymentor.utils.calc

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

enum class AngleUnit { DEG, RAD, GRAD }

/** Lỗi của máy tính, hiển thị đúng kiểu Casio. */
class CalcError(val kind: Kind) : Exception(kind.label) {
    enum class Kind(val label: String) { MATH("Math ERROR"), SYNTAX("Syntax ERROR") }
}

/**
 * Giá trị tính được: luôn có [d] (số thực). Khi phép tính còn chính xác thì kèm [frac] (phân số) hoặc dạng căn
 * `surdCoef·√surdRad` (vd 2√3) để hiển thị "tự nhiên" như Casio fx-580VN X.
 */
class CalcValue private constructor(
    val d: Double,
    val frac: Frac? = null,
    val surdCoef: Frac? = null,
    val surdRad: BigInteger? = null
) {
    val isExact: Boolean get() = frac != null || surdCoef != null

    companion object {
        fun ofDouble(d: Double) = CalcValue(d)
        fun ofFrac(f: Frac) = CalcValue(f.toDouble(), frac = f)
        fun ofSurd(coef: Frac, rad: BigInteger): CalcValue {
            if (rad == BigInteger.ONE) return ofFrac(coef)
            return CalcValue(coef.toDouble() * sqrt(rad.toDouble()), surdCoef = coef, surdRad = rad)
        }
    }
}

/**
 * Bộ tính biểu thức kiểu Casio fx-580VN X (hiển thị tự nhiên). Biểu thức dùng ký hiệu hiển thị: `+ − × ÷ ^ ( )`,
 * hàm `sin( cos( tan( asin( acos( atan( sinh( cosh( tanh( log( ln( √( ∛( abs( exp(`, hằng `π e`, `Ans`, biến `A B C D X Y M`,
 * hậu tố `² ³ ⁻¹ ! %`, toán tử `nPr nCr`, số mũ `ᴇ` (×10^).
 * Hàm thuần — kiểm thử được trên JVM.
 */
class CalcEngine(
    var angleUnit: AngleUnit = AngleUnit.DEG,
    var ans: CalcValue = CalcValue.ofFrac(Frac.ZERO),
    val vars: MutableMap<Char, CalcValue> = mutableMapOf()
) {

    fun evaluate(expression: String): CalcValue {
        val tokens = tokenize(expression)
        if (tokens.isEmpty()) throw CalcError(CalcError.Kind.SYNTAX)
        val p = Parser(tokens)
        val v = p.parseExpr()
        if (p.pos != tokens.size) throw CalcError(CalcError.Kind.SYNTAX)
        if (v.d.isNaN() || v.d.isInfinite()) throw CalcError(CalcError.Kind.MATH)
        return v
    }

    // ── Tách token ───────────────────────────────────────────────────────────

    private sealed interface Tok {
        data class Num(val text: String) : Tok
        data class Op(val c: Char) : Tok
        data class Func(val name: String) : Tok
        data class Name(val name: String) : Tok
        data object LParen : Tok
        data object RParen : Tok
        data class Post(val c: String) : Tok
    }

    private val functions = listOf(
        "asin", "acos", "atan", "sinh", "cosh", "tanh", "sin", "cos", "tan", "log", "ln", "abs", "exp", "√", "∛"
    )

    private fun tokenize(src: String): List<Tok> {
        val out = mutableListOf<Tok>()
        var i = 0
        while (i < src.length) {
            val c = src[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || c == '.' -> {
                    var j = i
                    var dot = false
                    while (j < src.length && (src[j].isDigit() || (src[j] == '.' && !dot))) {
                        if (src[j] == '.') dot = true
                        j++
                    }
                    var text = src.substring(i, j)
                    if (text == ".") throw CalcError(CalcError.Kind.SYNTAX)
                    // Số mũ ×10^: `ᴇ` theo sau là số nguyên có dấu
                    if (j < src.length && src[j] == 'ᴇ') {
                        var k = j + 1
                        if (k < src.length && (src[k] == '-' || src[k] == '−' || src[k] == '+')) k++
                        val expStart = k
                        while (k < src.length && src[k].isDigit()) k++
                        if (k == expStart) throw CalcError(CalcError.Kind.SYNTAX)
                        text += "E" + src.substring(j + 1, k).replace('−', '-')
                        j = k
                    }
                    out += Tok.Num(text)
                    i = j
                }
                c in "+−-×÷*/^" -> { out += Tok.Op(when (c) { '-' -> '−'; '*' -> '×'; '/' -> '÷'; else -> c }); i++ }
                c == '(' -> { out += Tok.LParen; i++ }
                c == ')' -> { out += Tok.RParen; i++ }
                c == '²' || c == '³' || c == '!' || c == '%' -> { out += Tok.Post(c.toString()); i++ }
                c == '⁻' && i + 1 < src.length && src[i + 1] == '¹' -> { out += Tok.Post("⁻¹"); i += 2 }
                c == 'π' -> { out += Tok.Name("π"); i++ }
                src.startsWith("Ans", i) -> { out += Tok.Name("Ans"); i += 3 }
                src.startsWith("nCr", i) -> { out += Tok.Op('C'); i += 3 }
                src.startsWith("nPr", i) -> { out += Tok.Op('P'); i += 3 }
                else -> {
                    val fn = functions.firstOrNull { src.startsWith(it, i) }
                    if (fn != null) {
                        out += Tok.Func(fn)
                        i += fn.length
                    } else if (c == 'e') { out += Tok.Name("e"); i++ }
                    else if (c in "ABCDXYM") { out += Tok.Name(c.toString()); i++ }
                    else throw CalcError(CalcError.Kind.SYNTAX)
                }
            }
        }
        return out
    }

    // ── Phân tích cú pháp + tính ─────────────────────────────────────────────

    private inner class Parser(val t: List<Tok>) {
        var pos = 0

        private fun peek(): Tok? = t.getOrNull(pos)

        fun parseExpr(): CalcValue {
            var left = parseTerm()
            while (true) {
                val tk = peek()
                if (tk is Tok.Op && (tk.c == '+' || tk.c == '−')) {
                    pos++
                    val right = parseTerm()
                    left = if (tk.c == '+') add(left, right) else sub(left, right)
                } else break
            }
            return left
        }

        /** Nhân / chia, gồm cả nhân ngầm: `2π`, `3(4+5)`, `2sin(30)`, `(1)(2)`. */
        private fun parseTerm(): CalcValue {
            var left = parseCombo()
            while (true) {
                val tk = peek()
                if (tk is Tok.Op && (tk.c == '×' || tk.c == '÷')) {
                    pos++
                    val right = parseCombo()
                    left = if (tk.c == '×') mul(left, right) else div(left, right)
                } else if (startsOperand(tk)) {
                    left = mul(left, parseCombo())
                } else break
            }
            return left
        }

        private fun startsOperand(tk: Tok?) =
            tk is Tok.Num || tk is Tok.Func || tk is Tok.Name || tk is Tok.LParen

        /** nCr / nPr (ưu tiên cao hơn nhân chia, như máy thật). */
        private fun parseCombo(): CalcValue {
            var left = parseUnary()
            while (true) {
                val tk = peek()
                if (tk is Tok.Op && (tk.c == 'C' || tk.c == 'P')) {
                    pos++
                    val right = parseUnary()
                    left = combo(left, right, tk.c == 'C')
                } else break
            }
            return left
        }

        private fun parseUnary(): CalcValue {
            val tk = peek()
            if (tk is Tok.Op && (tk.c == '−' || tk.c == '+')) {
                pos++
                val v = parseUnary()
                return if (tk.c == '−') neg(v) else v
            }
            return parsePower()
        }

        private fun parsePower(): CalcValue {
            val base = parsePostfix()
            val tk = peek()
            if (tk is Tok.Op && tk.c == '^') {
                pos++
                val exp = parseUnary()   // luỹ thừa kết hợp phải: 2^3^2 = 2^9; cho phép 2^−1
                return pow(base, exp)
            }
            return base
        }

        private fun parsePostfix(): CalcValue {
            var v = parsePrimary()
            while (true) {
                val tk = peek()
                if (tk is Tok.Post) {
                    pos++
                    v = when (tk.c) {
                        "²" -> pow(v, CalcValue.ofFrac(Frac.of(2)))
                        "³" -> pow(v, CalcValue.ofFrac(Frac.of(3)))
                        "⁻¹" -> div(CalcValue.ofFrac(Frac.ONE), v)
                        "!" -> factorial(v)
                        "%" -> div(v, CalcValue.ofFrac(Frac.of(100)))
                        else -> throw CalcError(CalcError.Kind.SYNTAX)
                    }
                } else break
            }
            return v
        }

        private fun parsePrimary(): CalcValue {
            val tk = peek() ?: throw CalcError(CalcError.Kind.SYNTAX)
            pos++
            return when (tk) {
                is Tok.Num -> number(tk.text)
                is Tok.LParen -> {
                    val v = parseExpr()
                    if (peek() is Tok.RParen) pos++   // dấu đóng ngoặc có thể thiếu ở cuối (như máy thật)
                    v
                }
                is Tok.Func -> {
                    val arg: CalcValue = if (peek() is Tok.LParen) {
                        pos++
                        val v = parseExpr()
                        if (peek() is Tok.RParen) pos++
                        v
                    } else parseUnary()
                    applyFunc(tk.name, arg)
                }
                is Tok.Name -> when (tk.name) {
                    "π" -> CalcValue.ofDouble(PI)
                    "e" -> CalcValue.ofDouble(Math.E)
                    "Ans" -> ans
                    else -> vars[tk.name[0]] ?: CalcValue.ofFrac(Frac.ZERO)
                }
                else -> throw CalcError(CalcError.Kind.SYNTAX)
            }
        }
    }

    // ── Số học chính xác khi có thể ──────────────────────────────────────────

    private fun number(text: String): CalcValue {
        val f = if (text.contains('E')) {
            val (m, e) = text.split('E')
            val mant = Frac.parse(m) ?: return CalcValue.ofDouble(text.toDouble())
            val exp = e.toIntOrNull() ?: throw CalcError(CalcError.Kind.SYNTAX)
            if (exp > 64 || exp < -64) return CalcValue.ofDouble(text.toDouble())
            mant * (Frac.of(10).powInt(exp) ?: return CalcValue.ofDouble(text.toDouble()))
        } else Frac.parse(text)
        return if (f != null) CalcValue.ofFrac(f) else CalcValue.ofDouble(text.toDouble())
    }

    private fun add(a: CalcValue, b: CalcValue): CalcValue {
        if (a.frac != null && b.frac != null) return CalcValue.ofFrac(a.frac + b.frac)
        if (a.surdRad != null && a.surdRad == b.surdRad) return CalcValue.ofSurd(a.surdCoef!! + b.surdCoef!!, a.surdRad)
        return CalcValue.ofDouble(a.d + b.d)
    }

    private fun sub(a: CalcValue, b: CalcValue): CalcValue = add(a, neg(b))

    private fun neg(a: CalcValue): CalcValue = when {
        a.frac != null -> CalcValue.ofFrac(-a.frac)
        a.surdRad != null -> CalcValue.ofSurd(-a.surdCoef!!, a.surdRad)
        else -> CalcValue.ofDouble(-a.d)
    }

    private fun mul(a: CalcValue, b: CalcValue): CalcValue {
        if (a.frac != null && b.frac != null) return CalcValue.ofFrac(a.frac * b.frac)
        if (a.surdRad != null && b.frac != null) return CalcValue.ofSurd(a.surdCoef!! * b.frac, a.surdRad)
        if (b.surdRad != null && a.frac != null) return CalcValue.ofSurd(b.surdCoef!! * a.frac, b.surdRad)
        if (a.surdRad != null && b.surdRad != null && a.surdRad == b.surdRad) {
            return CalcValue.ofFrac(a.surdCoef!! * b.surdCoef!! * Frac.of(a.surdRad.toLong()))
        }
        return CalcValue.ofDouble(a.d * b.d)
    }

    private fun div(a: CalcValue, b: CalcValue): CalcValue {
        if (b.d == 0.0) throw CalcError(CalcError.Kind.MATH)
        if (a.frac != null && b.frac != null) return CalcValue.ofFrac(a.frac / b.frac)
        if (a.surdRad != null && b.frac != null) return CalcValue.ofSurd(a.surdCoef!! / b.frac, a.surdRad)
        return CalcValue.ofDouble(a.d / b.d)
    }

    private fun pow(a: CalcValue, e: CalcValue): CalcValue {
        if (a.frac != null && e.frac != null && e.frac.isInteger && e.frac.num.bitLength() < 31) {
            val n = e.frac.num.toInt()
            a.frac.powInt(n)?.let { return CalcValue.ofFrac(it) }
            if (a.frac.signum == 0 && n < 0) throw CalcError(CalcError.Kind.MATH)
        }
        // Căn qua luỹ thừa 1/2 hoặc 1/3 của số nguyên dương
        if (a.frac != null && a.frac.isInteger && a.frac.signum > 0 && e.frac != null &&
            e.frac.den == TWO && e.frac.num == BigInteger.ONE
        ) return sqrtValue(a)
        if (a.d < 0 && (e.frac == null || !e.frac.isInteger)) throw CalcError(CalcError.Kind.MATH)
        val r = a.d.pow(e.d)
        if (r.isNaN() || r.isInfinite()) throw CalcError(CalcError.Kind.MATH)
        return CalcValue.ofDouble(r)
    }

    private fun factorial(a: CalcValue): CalcValue {
        val f = a.frac
        if (f == null || !f.isInteger || f.signum < 0 || f.num > BigInteger.valueOf(69)) throw CalcError(CalcError.Kind.MATH)
        var r = BigInteger.ONE
        for (i in 2..f.num.toInt()) r *= BigInteger.valueOf(i.toLong())
        return CalcValue.ofFrac(Frac.of(r, BigInteger.ONE))
    }

    private fun combo(n: CalcValue, r: CalcValue, comb: Boolean): CalcValue {
        val nf = n.frac
        val rf = r.frac
        if (nf == null || rf == null || !nf.isInteger || !rf.isInteger || rf.signum < 0 || nf.num < rf.num) {
            throw CalcError(CalcError.Kind.MATH)
        }
        val nn = nf.num.toInt()
        val rr = rf.num.toInt()
        var res = BigInteger.ONE
        for (i in 0 until rr) res *= BigInteger.valueOf((nn - i).toLong())
        if (comb) for (i in 2..rr) res /= BigInteger.valueOf(i.toLong())
        return CalcValue.ofFrac(Frac.of(res, BigInteger.ONE))
    }

    /** √ chính xác: số nguyên ⇒ a√b đã rút gọn; phân số bình phương hoàn hảo ⇒ phân số; còn lại ⇒ số thực. */
    private fun sqrtValue(a: CalcValue): CalcValue {
        if (a.d < 0) throw CalcError(CalcError.Kind.MATH)
        val f = a.frac
        if (f != null && f.signum >= 0) {
            val nr = isqrt(f.num)
            val dr = isqrt(f.den)
            if (nr * nr == f.num && dr * dr == f.den) return CalcValue.ofFrac(Frac.of(nr, dr))
            if (f.isInteger) {
                val (k, m) = simplifySqrt(f.num)
                return CalcValue.ofSurd(Frac.of(k, BigInteger.ONE), m)
            }
            // √(p/q) = √(p·q)/q
            val (k, m) = simplifySqrt(f.num * f.den)
            return CalcValue.ofSurd(Frac.of(k, f.den), m)
        }
        return CalcValue.ofDouble(sqrt(a.d))
    }

    /** Căn nguyên (Newton) — không dùng BigInteger.sqrt() vì chỉ có từ API 33. */
    private fun isqrt(n: BigInteger): BigInteger {
        if (n.signum() <= 0) return BigInteger.ZERO
        var x = BigInteger.ONE.shiftLeft((n.bitLength() + 1) / 2)
        while (true) {
            val y = (x + n / x).shiftRight(1)
            if (y >= x) return x
            x = y
        }
    }

    /** n = k²·m với m không chứa thừa số chính phương ⇒ (k, m). */
    private fun simplifySqrt(n: BigInteger): Pair<BigInteger, BigInteger> {
        if (n.signum() == 0) return BigInteger.ZERO to BigInteger.ONE
        var k = BigInteger.ONE
        var m = n
        var p = TWO
        while (p * p <= m && p < BigInteger.valueOf(200_000)) {
            val pp = p * p
            while ((m % pp).signum() == 0) { m /= pp; k *= p }
            p += BigInteger.ONE
        }
        return k to m
    }

    // ── Hàm lượng giác & còn lại ─────────────────────────────────────────────

    private fun toRad(x: Double) = when (angleUnit) {
        AngleUnit.DEG -> Math.toRadians(x)
        AngleUnit.RAD -> x
        AngleUnit.GRAD -> x * PI / 200.0
    }

    private fun fromRad(x: Double) = when (angleUnit) {
        AngleUnit.DEG -> Math.toDegrees(x)
        AngleUnit.RAD -> x
        AngleUnit.GRAD -> x * 200.0 / PI
    }

    /** Làm tròn nhiễu số học (sin 180° = 1.2e-16 ⇒ 0) về 12 chữ số có nghĩa. */
    private fun clean(x: Double): Double {
        if (x == 0.0 || x.isNaN() || x.isInfinite()) return x
        return BigDecimal(x).round(MathContext(12, RoundingMode.HALF_UP)).toDouble().let {
            if (abs(it) < 1e-12) 0.0 else it
        }
    }

    private fun applyFunc(name: String, a: CalcValue): CalcValue {
        val x = a.d
        return when (name) {
            "√" -> sqrtValue(a)
            "∛" -> {
                val r = cbrt(x)
                val rr = Math.round(r).toDouble()
                if (abs(r - rr) < 1e-9 && a.frac != null && a.frac.isInteger) CalcValue.ofFrac(Frac.of(rr.toLong())) else CalcValue.ofDouble(r)
            }
            "abs" -> if (a.frac != null) CalcValue.ofFrac(if (a.frac.signum < 0) -a.frac else a.frac) else CalcValue.ofDouble(abs(x))
            "exp" -> CalcValue.ofDouble(exp(x))
            "ln" -> { if (x <= 0) throw CalcError(CalcError.Kind.MATH); CalcValue.ofDouble(clean(ln(x))) }
            "log" -> {
                if (x <= 0) throw CalcError(CalcError.Kind.MATH)
                val r = clean(log10(x))
                val rr = Math.round(r).toDouble()
                if (abs(r - rr) < 1e-12) CalcValue.ofFrac(Frac.of(rr.toLong())) else CalcValue.ofDouble(r)
            }
            "sin" -> trigResult(sin(toRad(x)))
            "cos" -> trigResult(cos(toRad(x)))
            "tan" -> {
                // tan 90° (cos = 0) ⇒ Math ERROR
                val rad = toRad(x)
                if (abs(cos(rad)) < 1e-12) throw CalcError(CalcError.Kind.MATH)
                trigResult(tan(rad))
            }
            "asin" -> { if (x < -1 || x > 1) throw CalcError(CalcError.Kind.MATH); CalcValue.ofDouble(clean(fromRad(asin(x)))) }
            "acos" -> { if (x < -1 || x > 1) throw CalcError(CalcError.Kind.MATH); CalcValue.ofDouble(clean(fromRad(acos(x)))) }
            "atan" -> CalcValue.ofDouble(clean(fromRad(atan(x))))
            "sinh" -> CalcValue.ofDouble(clean(sinh(x)))
            "cosh" -> CalcValue.ofDouble(clean(cosh(x)))
            "tanh" -> CalcValue.ofDouble(clean(tanh(x)))
            else -> throw CalcError(CalcError.Kind.SYNTAX)
        }
    }

    /** Kết quả lượng giác: gần số nguyên / nửa nguyên ⇒ trả về phân số chính xác (sin 30° = 1/2). */
    private fun trigResult(raw: Double): CalcValue {
        val r = clean(raw)
        val twice = r * 2
        val rt = Math.round(twice).toDouble()
        if (abs(twice - rt) < 1e-11) return CalcValue.ofFrac(Frac.of(rt.toLong().toBigInteger(), TWO))
        return CalcValue.ofDouble(r)
    }

    private fun Long.toBigInteger(): BigInteger = BigInteger.valueOf(this)

    companion object {
        private val TWO: BigInteger = BigInteger.valueOf(2)

        /** Giá trị thực làm tròn tối đa 10 chữ số có nghĩa, bỏ số 0 thừa; rất lớn / rất nhỏ ⇒ dạng a×10^n. */
        fun formatDecimal(d: Double): String {
            if (d == 0.0) return "0"
            val ad = abs(d)
            val bd = BigDecimal(d).round(MathContext(10, RoundingMode.HALF_UP))
            if (ad >= 1e10 || ad < 1e-9) {
                val s = String.format("%.9E", bd.toDouble())
                val mant = s.substringBefore('E').trimEnd('0').trimEnd('.')
                val exp = s.substringAfter('E').toInt()
                return "${mant}×10^$exp"
            }
            return bd.stripTrailingZeros().toPlainString()
        }

        /** Dạng "tự nhiên": 7, −3/4, 2√3, 3√5/2. [exactPreferred]=false ⇒ ép về thập phân (nút S⇔D). */
        fun format(v: CalcValue, exactPreferred: Boolean = true): String {
            if (exactPreferred) {
                v.frac?.let { return it.toString().replace('-', '−') }
                if (v.surdCoef != null && v.surdRad != null) {
                    val c = v.surdCoef
                    val sign = if (c.signum < 0) "−" else ""
                    val n = c.num.abs()
                    val root = "√${v.surdRad}"
                    val numer = if (n == BigInteger.ONE) root else "$n$root"
                    return if (c.isInteger) "$sign$numer" else "$sign$numer/${c.den}"
                }
            }
            return formatDecimal(v.d).replace('-', '−')
        }

        /** `true` nếu kết quả có dạng phân số / căn nên nút S⇔D có tác dụng. */
        fun canToggle(v: CalcValue): Boolean =
            (v.frac != null && !v.frac.isInteger) || v.surdRad != null

        @Suppress("unused") private fun floorSafe(x: Double) = floor(x)
    }
}
