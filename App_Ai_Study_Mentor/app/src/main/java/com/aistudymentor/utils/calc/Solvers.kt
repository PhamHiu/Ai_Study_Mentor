package com.aistudymentor.utils.calc

import java.math.BigInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.sqrt

/** Chế độ giải phương trình / hệ phương trình (EQN) và thống kê / đổi cơ số của máy tính Casio fx-580. */
object Solvers {

    private fun fmt(d: Double): String = CalcEngine.formatDecimal(clean(d)).replace('-', '−')

    private fun clean(d: Double): Double = if (abs(d) < 1e-11) 0.0 else d

    private fun fmtFrac(f: Frac): String = f.toString().replace('-', '−')

    /** Giải a·x² + b·x + c = 0; nghiệm hữu tỉ / căn hiển thị chính xác, phức dạng p ± qi. */
    fun quadratic(a: Double, b: Double, c: Double): List<String> {
        if (a == 0.0) return linear(b, c)
        val aF = Frac.parse(a.toString())
        val bF = Frac.parse(b.toString())
        val cF = Frac.parse(c.toString())
        val d = b * b - 4 * a * c
        if (aF != null && bF != null && cF != null) {
            val dF = bF * bF - Frac.of(4) * aF * cF
            if (dF.signum >= 0) {
                val root = sqrtExact(dF)
                if (root != null) {
                    val x1 = (-bF + root) / (Frac.of(2) * aF)
                    val x2 = (-bF - root) / (Frac.of(2) * aF)
                    return if (x1 == x2) listOf("x = ${fmtFrac(x1)}", "Δ = ${fmtFrac(dF)}")
                    else listOf("x₁ = ${fmtFrac(x1)}", "x₂ = ${fmtFrac(x2)}", "Δ = ${fmtFrac(dF)}")
                }
            }
        }
        return if (d >= 0) {
            val s = sqrt(d)
            listOf("x₁ = ${fmt((-b + s) / (2 * a))}", "x₂ = ${fmt((-b - s) / (2 * a))}", "Δ = ${fmt(d)}")
        } else {
            val re = -b / (2 * a)
            val im = sqrt(-d) / (2 * a)
            listOf("x₁ = ${fmt(re)} + ${fmt(abs(im))}i", "x₂ = ${fmt(re)} − ${fmt(abs(im))}i", "Δ = ${fmt(d)}")
        }
    }

    /** Giải a·x³ + b·x² + c·x + d = 0 (nghiệm thực + phức). */
    fun cubic(a: Double, b: Double, c: Double, d: Double): List<String> {
        if (a == 0.0) return quadratic(b, c, d)
        val bb = b / a
        val cc = c / a
        val dd = d / a
        val p = cc - bb * bb / 3
        val q = 2 * bb * bb * bb / 27 - bb * cc / 3 + dd
        val shift = -bb / 3
        val disc = q * q / 4 + p * p * p / 27
        val out = mutableListOf<String>()
        if (disc > 1e-12) {
            val s = sqrt(disc)
            val u = cbrt(-q / 2 + s)
            val v = cbrt(-q / 2 - s)
            val x1 = u + v + shift
            val re = -(u + v) / 2 + shift
            val im = (u - v) * sqrt(3.0) / 2
            out += "x₁ = ${fmt(x1)}"
            out += "x₂ = ${fmt(re)} + ${fmt(abs(im))}i"
            out += "x₃ = ${fmt(re)} − ${fmt(abs(im))}i"
        } else if (abs(disc) <= 1e-12) {
            val u = cbrt(-q / 2)
            val x1 = 2 * u + shift
            val x2 = -u + shift
            out += if (abs(x1 - x2) < 1e-9) listOf("x = ${fmt(x1)}") else listOf("x₁ = ${fmt(x1)}", "x₂ = ${fmt(x2)}")
        } else {
            val r = sqrt(-p * p * p / 27)
            val phi = acos((-q / 2 / r).coerceIn(-1.0, 1.0))
            val m = 2 * sqrt(-p / 3)
            for (k in 0..2) out += "x${"₁₂₃"[k]} = ${fmt(m * cos((phi + 2 * PI * k) / 3) + shift)}"
        }
        return out
    }

    private fun linear(b: Double, c: Double): List<String> =
        if (b == 0.0) listOf(if (c == 0.0) "Vô số nghiệm" else "Vô nghiệm") else listOf("x = ${fmt(-c / b)}")

    /** Giải hệ n phương trình n ẩn (n = 2 hoặc 3) bằng khử Gauss chính xác trên phân số; [m] là ma trận mở rộng n×(n+1). */
    fun linearSystem(m: Array<DoubleArray>): List<String> {
        val n = m.size
        val names = listOf("x", "y", "z")
        val a = Array(n) { i -> Array(n + 1) { j -> Frac.parse(m[i][j].toString()) ?: return numericSystem(m) } }
        var row = 0
        val pivotCol = IntArray(n) { -1 }
        for (col in 0 until n) {
            var sel = -1
            for (r in row until n) if (a[r][col].signum != 0) { sel = r; break }
            if (sel < 0) continue
            val tmp = a[row]; a[row] = a[sel]; a[sel] = tmp
            val pv = a[row][col]
            for (j in 0..n) a[row][j] = a[row][j] / pv
            for (r in 0 until n) if (r != row && a[r][col].signum != 0) {
                val factor = a[r][col]
                for (j in 0..n) a[r][j] = a[r][j] - factor * a[row][j]
            }
            pivotCol[row] = col
            row++
        }
        for (r in row until n) if (a[r][n].signum != 0) return listOf("Vô nghiệm")
        if (row < n) return listOf("Vô số nghiệm")
        return (0 until n).map { i -> "${names[i]} = ${fmtFrac(a[i][n])}" }
    }

    private fun numericSystem(m: Array<DoubleArray>): List<String> {
        val n = m.size
        val a = Array(n) { m[it].copyOf() }
        for (col in 0 until n) {
            var best = col
            for (r in col + 1 until n) if (abs(a[r][col]) > abs(a[best][col])) best = r
            if (abs(a[best][col]) < 1e-12) return listOf("Vô nghiệm hoặc vô số nghiệm")
            val t = a[col]; a[col] = a[best]; a[best] = t
            for (r in 0 until n) if (r != col) {
                val f = a[r][col] / a[col][col]
                for (j in col..n) a[r][j] -= f * a[col][j]
            }
        }
        val names = listOf("x", "y", "z")
        return (0 until n).map { "${names[it]} = ${fmt(a[it][n] / a[it][it])}" }
    }

    private fun sqrtExact(f: Frac): Frac? {
        fun isqrt(n: BigInteger): BigInteger {
            if (n.signum() <= 0) return BigInteger.ZERO
            var x = BigInteger.ONE.shiftLeft((n.bitLength() + 1) / 2)
            while (true) {
                val y = (x + n / x).shiftRight(1)
                if (y >= x) return x
                x = y
            }
        }
        val nr = isqrt(f.num)
        val dr = isqrt(f.den)
        return if (nr * nr == f.num && dr * dr == f.den) Frac.of(nr, dr) else null
    }

    // ── Thống kê 1 biến ──────────────────────────────────────────────────────

    /** Thống kê 1 biến: n, Σx, Σx², x̄, σx (tổng thể), sx (mẫu), min, max, trung vị. */
    fun statistics(values: List<Double>): List<String> {
        if (values.isEmpty()) return listOf("Chưa có dữ liệu")
        val n = values.size
        val sum = values.sum()
        val sumSq = values.sumOf { it * it }
        val mean = sum / n
        val varPop = values.sumOf { (it - mean) * (it - mean) } / n
        val sorted = values.sorted()
        val median = if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2
        val out = mutableListOf(
            "n = $n", "Σx = ${fmt(sum)}", "Σx² = ${fmt(sumSq)}", "x̄ = ${fmt(mean)}",
            "σx = ${fmt(sqrt(varPop))}"
        )
        out += if (n > 1) "sx = ${fmt(sqrt(values.sumOf { (it - mean) * (it - mean) } / (n - 1)))}" else "sx = Math ERROR"
        out += "min = ${fmt(sorted.first())}"
        out += "Q2 (trung vị) = ${fmt(median)}"
        out += "max = ${fmt(sorted.last())}"
        return out
    }

    // ── Đổi hệ cơ số ─────────────────────────────────────────────────────────

    /** Đổi số nguyên [text] ở cơ số [fromBase] sang DEC/HEX/BIN/OCT (số âm theo bù hai 32 bit như Casio). */
    fun baseConvert(text: String, fromBase: Int): List<String> {
        val clean = text.trim().uppercase()
        if (clean.isEmpty()) return listOf("Nhập một số nguyên")
        val value = try {
            java.lang.Long.parseLong(clean, fromBase)
        } catch (_: NumberFormatException) {
            return listOf("Syntax ERROR")
        }
        val limited = value.toInt().toLong() and 0xFFFFFFFFL
        val u = if (value in Int.MIN_VALUE..Int.MAX_VALUE) limited else return listOf("Math ERROR")
        return listOf(
            "DEC = $value",
            "HEX = ${java.lang.Long.toHexString(u).uppercase()}",
            "BIN = ${java.lang.Long.toBinaryString(u)}",
            "OCT = ${java.lang.Long.toOctalString(u)}"
        )
    }
}
