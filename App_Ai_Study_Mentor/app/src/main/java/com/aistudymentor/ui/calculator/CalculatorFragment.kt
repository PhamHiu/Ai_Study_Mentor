package com.aistudymentor.ui.calculator

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentCalculatorBinding
import com.aistudymentor.utils.Pal
import com.aistudymentor.utils.calc.AngleUnit
import com.aistudymentor.utils.calc.CalcEngine
import com.aistudymentor.utils.calc.CalcError
import com.aistudymentor.utils.calc.CalcValue
import com.aistudymentor.utils.calc.Solvers
import dagger.hilt.android.AndroidEntryPoint

/**
 * Máy tính Casio fx-580: bàn phím khoa học có SHIFT / ALPHA, hiển thị tự nhiên (phân số, căn), DEG/RAD/GRAD, Ans, biến A-D X Y M,
 * cùng các chế độ EQN (giải phương trình bậc 2, 3 và hệ 2–3 ẩn), STAT (thống kê 1 biến) và BASE-N (đổi cơ số).
 * Phép tính nằm ở [CalcEngine] / [Solvers] (hàm thuần).
 */
@AndroidEntryPoint
class CalculatorFragment : Fragment(R.layout.fragment_calculator) {

    private var _binding: FragmentCalculatorBinding? = null
    private val binding get() = _binding!!

    private val engine = CalcEngine()
    private val expr = StringBuilder()
    private var cursor = 0
    private var shift = false
    private var alpha = false
    private var stoPending = false
    private var justEvaluated = false
    private var lastResult: CalcValue? = null
    private var showExact = true
    private var error: String? = null
    private var mode = Mode.COMP

    private enum class Mode(val label: String) { COMP("COMP"), EQN("EQN"), STAT("STAT"), BASE("BASE-N") }

    /** Một phím: nhãn chính, nhãn khi SHIFT, chuỗi chèn vào biểu thức (nếu là phím thường) và loại. */
    private class Key(
        val label: String,
        val shiftLabel: String? = null,
        val insert: String? = null,
        val shiftInsert: String? = null,
        val kind: Kind = Kind.INSERT
    )

    private enum class Kind { INSERT, DIGIT, OP, FUNC, SPECIAL, EQUALS, CLEAR }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentCalculatorBinding.bind(view)
        binding.btnCalcBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnCalcAngle.setOnClickListener { cycleAngleUnit() }
        buildModeChips()
        buildVarChips()
        showMode(Mode.COMP)
        refreshLcd()
    }

    // ── Chế độ ───────────────────────────────────────────────────────────────

    private fun buildModeChips() {
        val row = binding.layoutCalcModes
        row.removeAllViews()
        Mode.values().forEach { m ->
            row.addView(chip(m.label, m == mode) { showMode(m) })
        }
    }

    private fun showMode(m: Mode) {
        mode = m
        buildModeChips()
        binding.panelCalc.removeAllViews()
        binding.layoutCalcVars.isVisible = false
        shift = false
        alpha = false
        when (m) {
            Mode.COMP -> binding.panelCalc.addView(buildKeypad())
            Mode.EQN -> binding.panelCalc.addView(buildEquationPanel())
            Mode.STAT -> binding.panelCalc.addView(buildStatPanel())
            Mode.BASE -> binding.panelCalc.addView(buildBasePanel())
        }
        binding.layoutCalcLcd.isVisible = m == Mode.COMP
        refreshLcd()
    }

    private fun cycleAngleUnit() {
        engine.angleUnit = when (engine.angleUnit) {
            AngleUnit.DEG -> AngleUnit.RAD
            AngleUnit.RAD -> AngleUnit.GRAD
            AngleUnit.GRAD -> AngleUnit.DEG
        }
        refreshLcd()
    }

    // ── Bàn phím COMP ────────────────────────────────────────────────────────

    private val keyRows: List<List<Key>> = listOf(
        listOf(
            Key("SHIFT", kind = Kind.SPECIAL), Key("ALPHA", kind = Kind.SPECIAL),
            Key("◀", kind = Kind.SPECIAL), Key("▶", kind = Kind.SPECIAL), Key("DEG", kind = Kind.SPECIAL)
        ),
        listOf(
            Key("x⁻¹", "x!", "⁻¹", "!", Kind.FUNC), Key("nCr", "nPr", "nCr", "nPr", Kind.FUNC),
            Key("xʸ", "ᴇ", "^", "ᴇ", Kind.FUNC), Key("√", "∛", "√(", "∛(", Kind.FUNC), Key("x²", "x³", "²", "³", Kind.FUNC)
        ),
        listOf(
            Key("(", insert = "(", kind = Kind.FUNC), Key(")", insert = ")", kind = Kind.FUNC),
            Key("log", "10ˣ", "log(", "10^(", Kind.FUNC), Key("ln", "eˣ", "ln(", "exp(", Kind.FUNC),
            Key("S⇔D", kind = Kind.SPECIAL)
        ),
        listOf(
            Key("sin", "sin⁻¹", "sin(", "asin(", Kind.FUNC), Key("cos", "cos⁻¹", "cos(", "acos(", Kind.FUNC),
            Key("tan", "tan⁻¹", "tan(", "atan(", Kind.FUNC), Key("|x|", "sinh", "abs(", "sinh(", Kind.FUNC),
            Key("STO", kind = Kind.SPECIAL)
        ),
        listOf(
            Key("(−)", insert = "−", kind = Kind.FUNC), Key("π", "e", "π", "e", Kind.FUNC),
            Key("×10ˣ", insert = "ᴇ", kind = Kind.FUNC), Key("M+", "M−", kind = Kind.SPECIAL), Key("Ans", insert = "Ans", kind = Kind.FUNC)
        ),
        listOf(
            Key("7", insert = "7", kind = Kind.DIGIT), Key("8", insert = "8", kind = Kind.DIGIT), Key("9", insert = "9", kind = Kind.DIGIT),
            Key("DEL", kind = Kind.CLEAR), Key("AC", kind = Kind.CLEAR)
        ),
        listOf(
            Key("4", insert = "4", kind = Kind.DIGIT), Key("5", insert = "5", kind = Kind.DIGIT), Key("6", insert = "6", kind = Kind.DIGIT),
            Key("×", insert = "×", kind = Kind.OP), Key("÷", insert = "÷", kind = Kind.OP)
        ),
        listOf(
            Key("1", insert = "1", kind = Kind.DIGIT), Key("2", insert = "2", kind = Kind.DIGIT), Key("3", insert = "3", kind = Kind.DIGIT),
            Key("+", insert = "+", kind = Kind.OP), Key("−", insert = "−", kind = Kind.OP)
        ),
        listOf(
            Key("0", insert = "0", kind = Kind.DIGIT), Key(".", insert = ".", kind = Kind.DIGIT), Key("%", insert = "%", kind = Kind.FUNC),
            Key("M", insert = "M", kind = Kind.FUNC), Key("=", kind = Kind.EQUALS)
        )
    )

    private fun buildKeypad(): View {
        val root = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        keyRows.forEachIndexed { index, rowKeys ->
            val row = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                    .apply { topMargin = if (index == 0) 0 else dp(6) }
            }
            rowKeys.forEachIndexed { i, key -> row.addView(keyView(key, i)) }
            root.addView(row)
        }
        return root
    }

    private fun keyView(key: Key, columnIndex: Int): View {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                .apply { marginStart = if (columnIndex == 0) 0 else dp(6) }
            background = keyBackground(key)
            isClickable = true
            isFocusable = true
        }
        if (key.shiftLabel != null) {
            box.addView(TextView(ctx).apply {
                text = key.shiftLabel
                setTextAppearance(R.style.TextAppearance_App_Chat_Caption_Bold)
                // Chữ chức năng phụ in nhỏ trên phím như máy Casio thật (thành phần đặc thù, quy chuẩn cho phép).
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                setTextColor(Pal.SUN_STRONG)
                gravity = Gravity.CENTER
            })
        }
        box.addView(TextView(ctx).apply {
            text = key.label
            setTextAppearance(
                if (key.kind == Kind.DIGIT) R.style.TextAppearance_App_Chat_Expression_Bold
                else R.style.TextAppearance_App_Chat_Small_Bold
            )
            setTextColor(keyTextColor(key))
            gravity = Gravity.CENTER
        })
        box.setOnClickListener { onKey(key) }
        return box
    }

    private fun keyTextColor(key: Key): Int = when {
        key.kind == Kind.EQUALS -> Pal.ON_TEAL
        key.label == "AC" || key.label == "DEL" -> Pal.WHITE
        key.label == "SHIFT" -> Pal.INK
        key.label == "ALPHA" -> Pal.WHITE
        else -> Pal.INK
    }

    private fun keyBackground(key: Key): android.graphics.drawable.Drawable {
        val fill = when {
            key.kind == Kind.EQUALS -> Pal.TEAL
            key.label == "AC" -> Pal.CORAL_STRONG
            key.label == "DEL" -> Pal.CORAL
            key.label == "SHIFT" -> Pal.SUN
            key.label == "ALPHA" -> Pal.CHAT_BLUE
            key.kind == Kind.DIGIT -> Pal.SURFACE
            key.kind == Kind.OP -> Pal.TEAL_SOFT
            else -> Pal.SURFACE_3
        }
        // Phím nổi khối như máy thật: mặt trên sáng (gradient), gờ tối ở dưới, viền mảnh; bấm vào thì lún xuống.
        val radius = dp(12).toFloat()
        val lip = dp(4)
        val edgeColor = shade(fill, 0.80f)        // gờ/bệ tối hơn phía dưới
        val faceTop = shade(fill, 1.10f)          // đỉnh mặt phím sáng hơn
        val stroke = if (isLightFill(fill)) Pal.LINE else shade(fill, 0.72f)

        fun edge() = GradientDrawable().apply { shape = GradientDrawable.RECTANGLE; cornerRadius = radius; setColor(edgeColor) }
        fun face() = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(faceTop, fill)
        ).apply { shape = GradientDrawable.RECTANGLE; cornerRadius = radius; setStroke(dp(1), stroke) }

        // Trạng thái thường: mặt phím nhô lên, chừa gờ tối ở ĐÁY.
        val normal = android.graphics.drawable.LayerDrawable(arrayOf(edge(), face())).apply {
            setLayerInset(1, 0, 0, 0, lip)
        }
        // Trạng thái bấm: mặt phím lún xuống, gờ tối chuyển lên ĐỈNH ⇒ cảm giác nhấn thật.
        val pressed = android.graphics.drawable.LayerDrawable(arrayOf(edge(), face())).apply {
            setLayerInset(1, 0, lip, 0, 0)
        }
        return android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    /** Trộn màu sáng/tối: factor < 1 làm tối, > 1 làm sáng (giữ nguyên alpha). */
    private fun shade(color: Int, factor: Float): Int {
        val a = Color.alpha(color)
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }

    private fun isLightFill(color: Int): Boolean =
        (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) > 200

    // ── Xử lý phím ───────────────────────────────────────────────────────────

    private fun onKey(key: Key) {
        error = null
        when (key.label) {
            "SHIFT" -> { shift = !shift; alpha = false; binding.layoutCalcVars.isVisible = false }
            "ALPHA" -> { alpha = !alpha; shift = false; binding.layoutCalcVars.isVisible = alpha }
            "◀" -> cursor = (cursor - 1).coerceAtLeast(0)
            "▶" -> cursor = (cursor + 1).coerceAtMost(expr.length)
            "DEG" -> cycleAngleUnit()
            "DEL" -> {
                if (cursor > 0) {
                    // Xóa nguyên cả token hàm ("sin(") nếu con trỏ đứng ngay sau nó
                    val before = expr.substring(0, cursor)
                    val token = TOKENS.firstOrNull { before.endsWith(it) } ?: before.takeLast(1)
                    expr.delete(cursor - token.length, cursor)
                    cursor -= token.length
                }
                justEvaluated = false
            }
            "AC" -> {
                expr.clear(); cursor = 0; lastResult = null; justEvaluated = false
                stoPending = false; shift = false; alpha = false
                binding.layoutCalcVars.isVisible = false
            }
            "S⇔D" -> { if (lastResult != null) showExact = !showExact }
            "STO" -> { if (lastResult != null) { stoPending = true; alpha = true; binding.layoutCalcVars.isVisible = true } }
            "M+" -> memoryAdd(subtract = shift)
            "=" -> evaluateExpression()
            else -> insertKey(key)
        }
        if (key.label != "SHIFT" && key.label != "ALPHA" && key.label != "STO") shift = if (key.shiftLabel != null) false else shift && key.label == "SHIFT"
        refreshLcd()
    }

    private fun insertKey(key: Key) {
        val text = (if (shift && key.shiftInsert != null) key.shiftInsert else key.insert) ?: return
        shift = false
        // Sau khi bấm "=": gõ số mới ⇒ biểu thức mới; gõ toán tử / hàm hậu tố ⇒ nối tiếp từ Ans
        if (justEvaluated) {
            val continues = key.kind == Kind.OP || text == "^" || text == "²" || text == "³" || text == "⁻¹" || text == "!" || text == "%" || text.startsWith("nC") || text.startsWith("nP")
            expr.clear(); cursor = 0
            if (continues) { expr.append("Ans"); cursor = 3 }
            justEvaluated = false
        }
        expr.insert(cursor, text)
        cursor += text.length
    }

    private fun insertVariable(name: Char) {
        if (stoPending) {
            lastResult?.let { engine.vars[name] = it }
            stoPending = false
            alpha = false
            binding.layoutCalcVars.isVisible = false
            refreshLcd()
            return
        }
        if (justEvaluated) { expr.clear(); cursor = 0; justEvaluated = false }
        expr.insert(cursor, name.toString())
        cursor += 1
        alpha = false
        binding.layoutCalcVars.isVisible = false
        refreshLcd()
    }

    private fun memoryAdd(subtract: Boolean) {
        val v = lastResult ?: return
        val current = engine.vars['M'] ?: CalcValue.ofFrac(com.aistudymentor.utils.calc.Frac.ZERO)
        val nextEngine = CalcEngine(engine.angleUnit, v, mutableMapOf('M' to current))
        engine.vars['M'] = runCatching { nextEngine.evaluate(if (subtract) "M−Ans" else "M+Ans") }.getOrDefault(current)
        shift = false
    }

    private fun evaluateExpression() {
        if (expr.isEmpty()) return
        try {
            val value = engine.evaluate(expr.toString())
            engine.ans = value
            lastResult = value
            showExact = true
            justEvaluated = true
        } catch (e: CalcError) {
            error = e.kind.label
            lastResult = null
            justEvaluated = false
        } catch (e: ArithmeticException) {
            error = CalcError.Kind.MATH.label
            lastResult = null
        }
    }

    // ── LCD ──────────────────────────────────────────────────────────────────

    private fun refreshLcd() {
        val b = _binding ?: return
        b.btnCalcAngle.text = engine.angleUnit.name
        b.tvCalcIndicators.text = listOfNotNull(
            if (shift) "S" else null, if (alpha) "A" else null, if (stoPending) "STO▶" else null,
            engine.angleUnit.name.first().toString(), if (engine.vars['M'] != null) "M" else null
        ).joinToString("  ")
        val shown = displayText(expr.toString())
        val cursorPos = displayText(expr.substring(0, cursor)).length
        b.tvCalcExpr.text = if (justEvaluated) shown else shown.substring(0, cursorPos) + "▏" + shown.substring(cursorPos)
        b.tvCalcResult.text = when {
            error != null -> error
            lastResult != null -> CalcEngine.format(lastResult!!, showExact)
            else -> ""
        }
        b.tvCalcResult.setTextColor(if (error != null) Pal.BAD else Pal.INK)
    }

    private fun displayText(raw: String): String =
        raw.replace("asin(", "sin⁻¹(").replace("acos(", "cos⁻¹(").replace("atan(", "tan⁻¹(")
            .replace("exp(", "e^(").replace("ᴇ", "×10^").replace("sinh(", "sinh(")

    // ── Chip biến A B C D X Y M ──────────────────────────────────────────────

    private fun buildVarChips() {
        val row = binding.layoutCalcVars
        row.removeAllViews()
        "ABCDXYM".forEach { ch ->
            row.addView(chip(ch.toString(), false) { insertVariable(ch) }.apply {
                (layoutParams as LinearLayout.LayoutParams).apply { width = 0; weight = 1f }
            })
        }
    }

    // ── EQN ──────────────────────────────────────────────────────────────────

    private enum class EqnType(val label: String, val coeffs: List<String>) {
        QUAD("ax²+bx+c=0", listOf("a", "b", "c")),
        CUBIC("ax³+bx²+cx+d=0", listOf("a", "b", "c", "d")),
        SYS2("Hệ 2 ẩn", listOf("a₁", "b₁", "c₁", "a₂", "b₂", "c₂")),
        SYS3("Hệ 3 ẩn", listOf("a₁", "b₁", "c₁", "d₁", "a₂", "b₂", "c₂", "d₂", "a₃", "b₃", "c₃", "d₃"))
    }

    private fun buildEquationPanel(): View {
        val ctx = requireContext()
        val scroll = ScrollView(ctx)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col)
        val formHolder = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val result = resultText()
        var current = EqnType.QUAD
        var fields: List<EditText> = emptyList()

        fun buildForm(type: EqnType) {
            current = type
            formHolder.removeAllViews()
            result.text = ""
            val perRow = when (type) { EqnType.QUAD -> 3; EqnType.CUBIC -> 4; EqnType.SYS2 -> 3; EqnType.SYS3 -> 4 }
            val list = mutableListOf<EditText>()
            type.coeffs.chunked(perRow).forEach { rowNames ->
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
                }
                rowNames.forEachIndexed { i, name ->
                    val et = numberField(name).also { list += it }
                    et.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = dp(6) }
                    row.addView(et)
                }
                formHolder.addView(row)
            }
            fields = list
        }

        val types = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val typeChips = EqnType.values().map { t ->
            chip(t.label, t == current) {
                buildForm(t)
                for (i in 0 until types.childCount) styleChip(types.getChildAt(i) as TextView, EqnType.values()[i] == t)
            }
        }
        typeChips.forEach { types.addView(it) }
        val typesScroll = android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(types) }
        buildForm(EqnType.QUAD)

        val solve = actionButton("Giải") {
            val v = fields.map { it.text.toString().trim().replace(',', '.').toDoubleOrNull() }
            if (v.any { it == null }) {
                result.text = "Nhập đủ hệ số"
            } else {
                val d = v.map { it!! }
                result.text = when (current) {
                    EqnType.QUAD -> Solvers.quadratic(d[0], d[1], d[2])
                    EqnType.CUBIC -> Solvers.cubic(d[0], d[1], d[2], d[3])
                    EqnType.SYS2 -> Solvers.linearSystem(arrayOf(doubleArrayOf(d[0], d[1], d[2]), doubleArrayOf(d[3], d[4], d[5])))
                    EqnType.SYS3 -> Solvers.linearSystem(
                        arrayOf(doubleArrayOf(d[0], d[1], d[2], d[3]), doubleArrayOf(d[4], d[5], d[6], d[7]), doubleArrayOf(d[8], d[9], d[10], d[11]))
                    )
                }.joinToString("\n")
            }
        }
        col.addView(typesScroll)
        col.addView(formHolder)
        col.addView(solve)
        col.addView(result)
        return scroll
    }

    // ── STAT ─────────────────────────────────────────────────────────────────

    private fun buildStatPanel(): View {
        val ctx = requireContext()
        val scroll = ScrollView(ctx)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col)
        val input = EditText(ctx).apply {
            hint = "Nhập các số cách nhau bởi dấu cách hoặc dấu phẩy (vd 5 7 7 9 10)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            gravity = Gravity.TOP
            background = fieldBackground()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setTextColor(Pal.INK)
            setHintTextColor(Pal.INK_3)
        }
        val result = resultText()
        col.addView(input)
        col.addView(actionButton("Tính thống kê 1 biến") {
            val nums = input.text.toString().split(Regex("[\\s,;]+")).filter { it.isNotBlank() }
                .map { it.replace(',', '.').toDoubleOrNull() }
            result.text = if (nums.any { it == null }) "Có giá trị không phải số" else Solvers.statistics(nums.map { it!! }).joinToString("\n")
        })
        col.addView(result)
        return scroll
    }

    // ── BASE-N ───────────────────────────────────────────────────────────────

    private fun buildBasePanel(): View {
        val ctx = requireContext()
        val scroll = ScrollView(ctx)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col)
        var base = 10
        val input = EditText(ctx).apply {
            hint = "Nhập số nguyên"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            background = fieldBackground()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setTextColor(Pal.INK)
            setHintTextColor(Pal.INK_3)
        }
        val result = resultText()
        val bases = listOf("DEC" to 10, "HEX" to 16, "BIN" to 2, "OCT" to 8)
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        bases.forEach { (name, value) ->
            row.addView(chip(name, value == base) {
                base = value
                for (i in 0 until row.childCount) styleChip(row.getChildAt(i) as TextView, bases[i].second == base)
            })
        }
        col.addView(row)
        col.addView(input.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) } })
        col.addView(actionButton("Đổi hệ cơ số") { result.text = Solvers.baseConvert(input.text.toString(), base).joinToString("\n") })
        col.addView(result)
        return scroll
    }

    // ── Tiện ích dựng view ───────────────────────────────────────────────────

    private fun chip(text: String, selected: Boolean, onClick: () -> Unit): TextView =
        TextView(requireContext()).apply {
            this.text = text
            setTextAppearance(R.style.TextAppearance_App_Chat_Small_Bold)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) }
            styleChip(this, selected)
            setOnClickListener { onClick() }
        }

    private fun styleChip(tv: TextView, selected: Boolean) {
        tv.background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(if (selected) Pal.TEAL else Pal.SURFACE)
            setStroke(dp(1), if (selected) Pal.TEAL else Pal.LINE)
        }
        tv.setTextColor(if (selected) Pal.ON_TEAL else Pal.INK_2)
    }

    private fun numberField(hint: String): EditText = EditText(requireContext()).apply {
        this.hint = hint
        setTextAppearance(R.style.TextAppearance_App_Chat_Body)
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        background = fieldBackground()
        setPadding(dp(10), dp(10), dp(10), dp(10))
        setTextColor(Pal.INK)
        setHintTextColor(Pal.INK_3)
        gravity = Gravity.CENTER
    }

    private fun fieldBackground() = GradientDrawable().apply {
        cornerRadius = dp(12).toFloat()
        setColor(Pal.SURFACE)
        setStroke(dp(1), Pal.LINE)
    }

    private fun actionButton(label: String, onClick: () -> Unit): TextView = TextView(requireContext()).apply {
        text = label
        setTextAppearance(R.style.TextAppearance_App_Chat_Highlight)
        setTextColor(Pal.ON_TEAL)
        gravity = Gravity.CENTER
        background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Pal.TEAL) }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(12) }
        setOnClickListener { onClick() }
    }

    private fun resultText(): TextView = TextView(requireContext()).apply {
        setTextAppearance(R.style.TextAppearance_App_Chat_Highlight_Regular)
        setTextColor(Pal.INK)
        setLineSpacing(dp(6).toFloat(), 1f)
        setTextIsSelectable(true)
        background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.parseColor("#E4F1E8")); setStroke(dp(1), Pal.LINE) }
        setPadding(dp(14), dp(12), dp(14), dp(12))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        /** Token nhiều ký tự để phím DEL xóa gọn một lần. */
        val TOKENS = listOf("asin(", "acos(", "atan(", "sinh(", "sin(", "cos(", "tan(", "log(", "ln(", "abs(", "exp(", "√(", "∛(", "nCr", "nPr", "Ans", "⁻¹")
    }
}
