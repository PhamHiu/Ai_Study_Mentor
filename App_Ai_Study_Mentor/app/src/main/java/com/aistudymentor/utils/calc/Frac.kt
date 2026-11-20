package com.aistudymentor.utils.calc

import java.math.BigInteger

/** Phân số tối giản (mẫu luôn dương) — dùng để máy tính Casio hiển thị kết quả chính xác dạng a/b. */
class Frac private constructor(val num: BigInteger, val den: BigInteger) {

    val isInteger: Boolean get() = den == BigInteger.ONE
    val signum: Int get() = num.signum()

    operator fun plus(o: Frac) = of(num * o.den + o.num * den, den * o.den)
    operator fun minus(o: Frac) = of(num * o.den - o.num * den, den * o.den)
    operator fun times(o: Frac) = of(num * o.num, den * o.den)
    operator fun div(o: Frac): Frac = of(num * o.den, den * o.num)
    operator fun unaryMinus() = Frac(num.negate(), den)

    fun toDouble(): Double = java.math.BigDecimal(num).divide(java.math.BigDecimal(den), java.math.MathContext.DECIMAL64).toDouble()

    /** Lũy thừa nguyên (|n| ≤ 64 để tránh số quá lớn); `null` nếu vượt giới hạn. */
    fun powInt(n: Int): Frac? {
        if (n > 64 || n < -64) return null
        return if (n >= 0) of(num.pow(n), den.pow(n)) else {
            if (num.signum() == 0) null else of(den.pow(-n), num.pow(-n))
        }
    }

    override fun equals(other: Any?) = other is Frac && num == other.num && den == other.den
    override fun hashCode() = num.hashCode() * 31 + den.hashCode()
    override fun toString() = if (isInteger) num.toString() else "$num/$den"

    companion object {
        val ZERO = Frac(BigInteger.ZERO, BigInteger.ONE)
        val ONE = Frac(BigInteger.ONE, BigInteger.ONE)

        fun of(n: Long): Frac = Frac(BigInteger.valueOf(n), BigInteger.ONE)

        /** Tạo phân số đã tối giản; mẫu 0 ⇒ ném [ArithmeticException]. */
        fun of(n: BigInteger, d: BigInteger): Frac {
            if (d.signum() == 0) throw ArithmeticException("Chia cho 0")
            if (n.signum() == 0) return ZERO
            val g = n.gcd(d)
            var nn = n / g
            var dd = d / g
            if (dd.signum() < 0) { nn = nn.negate(); dd = dd.negate() }
            return Frac(nn, dd)
        }

        /** Số thập phân hữu hạn (vd "0.25") ⇒ phân số chính xác; sai định dạng ⇒ `null`. */
        fun parse(text: String): Frac? = try {
            val bd = java.math.BigDecimal(text)
            val unscaled = bd.unscaledValue()
            val scale = bd.scale()
            if (scale >= 0) of(unscaled, BigInteger.TEN.pow(scale)) else of(unscaled * BigInteger.TEN.pow(-scale), BigInteger.ONE)
        } catch (_: Exception) { null }
    }
}
