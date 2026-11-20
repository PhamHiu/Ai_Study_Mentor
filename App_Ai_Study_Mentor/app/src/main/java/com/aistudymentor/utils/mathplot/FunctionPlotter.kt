package com.aistudymentor.utils.mathplot

/** Một đường cần vẽ: nhãn (biểu thức) + các điểm (x, y) đã lọc hữu hạn. */
data class PlotSeries(val label: String, val points: List<Pair<Float, Float>>)

/** Nội dung một khối đồ thị: các đường + khoảng x. */
data class GraphSpec(val series: List<PlotSeries>, val xMin: Double, val xMax: Double)

/**
 * Đọc khối `<graph>…</graph>` AI trả về và lấy điểm để [com.github.mikephil.charting] vẽ.
 * Dùng thẻ `<graph>` thay vì ```` ```graph ```` vì pipeline làm sạch của app xóa mọi dấu ```` ` ```` nhưng giữ `< >`.
 *
 * Cú pháp khối (mỗi dòng một thứ):
 * - `x: -5..5` (tùy chọn) — khoảng x; thiếu thì dùng mặc định.
 * - `y = x^2 - 2x + 1` hoặc chỉ `x^2 - 2x + 1` — mỗi dòng một hàm.
 */
object FunctionPlotter {

    const val DEFAULT_X_MIN = -10.0
    const val DEFAULT_X_MAX = 10.0
    private const val SAMPLES = 240
    private const val Y_CLIP = 1_000_000.0

    private val BLOCK = Regex("<graph>\\s*(.*?)</graph>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val RANGE = Regex("""x\s*:\s*(-?\d+(?:\.\d+)?)\s*(?:\.\.|,|đến|->|→)\s*(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)

    /** Khối graph đầu tiên trong [markdown], hoặc `null` nếu không có. */
    fun extractGraphBlock(markdown: String): String? =
        BLOCK.find(markdown)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }

    /** Phần văn bản còn lại sau khi bỏ mọi khối graph (để hiện chữ bình thường). */
    fun stripGraphBlocks(markdown: String): String =
        BLOCK.replace(markdown, "").trim()

    /** Phân tích khối + lấy điểm. `null` nếu không có hàm nào vẽ được. */
    fun parse(block: String): GraphSpec? {
        val lines = block.lines().map { it.trim() }.filter { it.isNotBlank() }
        var xMin = DEFAULT_X_MIN
        var xMax = DEFAULT_X_MAX
        val exprs = ArrayList<String>()
        for (line in lines) {
            val range = RANGE.find(line)
            if (range != null && line.lowercase().startsWith("x")) {
                val a = range.groupValues[1].toDouble()
                val b = range.groupValues[2].toDouble()
                if (a < b) { xMin = a; xMax = b }
                continue
            }
            exprs += line.substringAfter("=", line).trim().removePrefix("y").trimStart('=', ' ').ifBlank { line }
        }
        val series = exprs.mapNotNull { raw ->
            val pts = runCatching { sample(raw, xMin, xMax) }.getOrNull()
            if (pts.isNullOrEmpty()) null else PlotSeries(raw, pts)
        }
        return if (series.isEmpty()) null else GraphSpec(series, xMin, xMax)
    }

    /** Lấy [SAMPLES] điểm của [expr] trên [xMin, xMax]; bỏ điểm vô hạn / NaN / quá lớn. */
    fun sample(expr: String, xMin: Double, xMax: Double): List<Pair<Float, Float>> {
        val f = ExpressionEvaluator(expr)
        val step = (xMax - xMin) / SAMPLES
        val out = ArrayList<Pair<Float, Float>>(SAMPLES + 1)
        var i = 0
        while (i <= SAMPLES) {
            val x = xMin + step * i
            val y = f.valueAt(x)
            if (y.isFinite() && kotlin.math.abs(y) <= Y_CLIP) out += x.toFloat() to y.toFloat()
            i++
        }
        return out
    }
}
