package com.aistudymentor.utils.mathplot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FunctionPlotterTest {

    private val message = """
        Đồ thị của hàm số:
        <graph>
        x: -2..2
        y = x^2
        </graph>
        Đây là một parabol.
    """.trimIndent()

    @Test fun extractsGraphBlock() {
        val block = FunctionPlotter.extractGraphBlock(message)
        assertNotNull(block)
        assertTrue(block!!.contains("x^2"))
    }

    @Test fun noBlockReturnsNull() {
        assertNull(FunctionPlotter.extractGraphBlock("Chỉ là chữ, không có đồ thị."))
    }

    @Test fun stripRemovesBlockKeepsText() {
        val text = FunctionPlotter.stripGraphBlocks(message)
        assertTrue(text.contains("parabol"))
        assertTrue(!text.contains("```"))
    }

    @Test fun parseReadsRangeAndFunction() {
        val spec = FunctionPlotter.parse("x: -2..2\ny = x^2")!!
        assertEquals(-2.0, spec.xMin, 1e-9)
        assertEquals(2.0, spec.xMax, 1e-9)
        assertEquals(1, spec.series.size)
        assertTrue(spec.series[0].points.isNotEmpty())
    }

    @Test fun parseSupportsMultipleFunctions() {
        val spec = FunctionPlotter.parse("y = x^2\ny = 2x + 1")!!
        assertEquals(2, spec.series.size)
    }

    @Test fun sampledParabolaHitsKnownPoint() {
        val points = FunctionPlotter.sample("x^2", -2.0, 2.0)
        val atTwo = points.minByOrNull { kotlin.math.abs(it.first - 2f) }!!
        assertEquals(4.0, atTwo.second.toDouble(), 0.1)
    }

    @Test fun invalidFunctionYieldsNull() {
        assertNull(FunctionPlotter.parse("y = foo(x)"))
    }
}
