package com.aistudymentor.utils.mathplot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ExpressionEvaluatorTest {
    private fun eval(expr: String, x: Double = 0.0) = ExpressionEvaluator(expr).valueAt(x)

    @Test fun precedence() = assertEquals(14.0, eval("2 + 3 * 4"), 1e-9)

    @Test fun powerIsRightAssociative() = assertEquals(512.0, eval("2^3^2"), 1e-9)

    @Test fun implicitMultiplicationWithCoefficient() = assertEquals(6.0, eval("2x", 3.0), 1e-9)

    @Test fun implicitMultiplicationWithParens() = assertEquals(6.0, eval("x(x+1)", 2.0), 1e-9)

    @Test fun quadratic() = assertEquals(4.0, eval("x^2 - 2x + 1", 3.0), 1e-9)

    @Test fun unaryMinusAppliesToPower() = assertEquals(-4.0, eval("-x^2", 2.0), 1e-9)

    @Test fun functionsAndConstants() {
        assertEquals(4.0, eval("sqrt(16)"), 1e-9)
        assertEquals(0.0, eval("sin(0)"), 1e-9)
        assertEquals(Math.PI, eval("pi"), 1e-9)
    }

    @Test fun decimalCommaBecomesDot() = assertEquals(3.0, eval("1,5 * 2"), 1e-9)

    @Test fun superscriptTwoIsPower() = assertEquals(9.0, eval("x²", 3.0), 1e-9)

    @Test fun invalidExpressionThrows() {
        assertThrows(IllegalArgumentException::class.java) { ExpressionEvaluator("2 + + ") }
    }

    @Test fun unknownNameThrows() {
        assertThrows(IllegalArgumentException::class.java) { ExpressionEvaluator("foo(2)") }
    }
}
