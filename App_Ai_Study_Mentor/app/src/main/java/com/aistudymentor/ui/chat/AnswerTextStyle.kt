package com.aistudymentor.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.aistudymentor.utils.AnswerMedia
import com.aistudymentor.utils.AnswerTextRules
import com.aistudymentor.utils.AnswerTextRules.Kind
import com.aistudymentor.utils.CodeHighlighter
import com.aistudymentor.utils.Pal

/**
 * Trình bày chữ câu trả lời AI giống nhau ở cả 3 phong cách: tiêu đề mục màu xanh đậm, `**từ khóa**` in đậm,
 * `` `mã` `` nền xám chữ đơn cách, khoảng trống giữa các đoạn gọn (nửa dòng) và luôn có khoảng thở trước tiêu đề.
 */
object AnswerTextStyle {

    private val HEADING_COLOR = Pal.TEAL_STRONG
    private val INLINE = Regex("\\*\\*(.+?)\\*\\*|`([^`\n]+)`")
    private val LEAD_LABEL = Regex(
        "^(Phân tích đề|Kết luận|Đáp án|Đáp số|Thử lại|ĐK|Ý nghĩa|Lưu ý|Hình minh họa|Nhận xét|Ví dụ)\\s*:",
        RegexOption.IGNORE_CASE
    )
    private val ARROWS = Regex("[⇔⇒]")

    fun clean(raw: String): String = AnswerTextRules.clean(raw)

    fun style(text: String): SpannableStringBuilder {
        val lines = text.split('\n')
        val kinds = AnswerTextRules.classify(lines)
        val out = SpannableStringBuilder()
        lines.forEachIndexed { i, line ->
            if (i > 0) {
                // Tiêu đề luôn tách khỏi đoạn trên bằng một dòng trống.
                val gapBeforeHeading = kinds[i] == Kind.HEADING && kinds[i - 1] != Kind.BLANK
                if (gapBeforeHeading) out.append('\n')
                val nl = out.length
                out.append('\n')
                // Ký tự xuống dòng kết thúc một DÒNG TRỐNG ⇒ dòng trống chỉ cao nửa dòng chữ (thoáng mà không hổng).
                if (gapBeforeHeading || kinds[i - 1] == Kind.BLANK) {
                    out.setSpan(RelativeSizeSpan(0.5f), nl, nl + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            when (kinds[i]) {
                Kind.BLANK -> Unit
                Kind.HEADING -> {
                    val start = out.length
                    appendInline(out, line.trim().removeSuffix("**").removePrefix("**"))
                    out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    out.setSpan(ForegroundColorSpan(HEADING_COLOR), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    out.setSpan(RelativeSizeSpan(1.05f), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                Kind.TEXT -> {
                    val start = out.length
                    appendInline(out, line)
                    val plain = out.subSequence(start, out.length).toString()
                    val lead = plain.length - plain.trimStart().length
                    LEAD_LABEL.find(plain.trimStart())?.let { m ->
                        val e = start + lead + m.range.last + 1
                        out.setSpan(StyleSpan(Typeface.BOLD), start + lead, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        out.setSpan(ForegroundColorSpan(HEADING_COLOR), start + lead, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    if (plain.trimStart().startsWith("•")) {
                        out.setSpan(ForegroundColorSpan(Pal.TEAL), start + lead, start + lead + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        // "• Nhãn:" ⇒ nhãn in đậm như từ khóa.
                        val labelEnd = AnswerTextRules.bulletLabelLength(plain)
                        if (labelEnd > 0) {
                            out.setSpan(StyleSpan(Typeface.BOLD), start + lead + 1, start + lead + labelEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    }
                }
            }
        }
        // "⇔" / "⇒" lấy từ font dự phòng nên nhỏ hơn chữ ⇒ phóng cho cân với phép tính.
        ARROWS.findAll(out).forEach { m ->
            out.setSpan(RelativeSizeSpan(1.35f), m.range.first, m.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return out
    }

    /** `**…**` ⇒ in đậm · `` `…` `` ⇒ chữ đơn cách nền xám; dấu ** lẻ (đang chảy chữ) bị bỏ. */
    private fun appendInline(out: SpannableStringBuilder, line: String) {
        var last = 0
        INLINE.findAll(line).forEach { m ->
            out.append(line.substring(last, m.range.first).replace("**", ""))
            val start = out.length
            val bold = m.groups[1]?.value
            if (bold != null) {
                out.append(bold)
                out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                out.setSpan(ForegroundColorSpan(Pal.INK), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else {
                out.append(' ').append(m.groupValues[2]).append(' ')
                out.setSpan(TypefaceSpan("monospace"), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                out.setSpan(BackgroundColorSpan(Pal.SURFACE_3), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                out.setSpan(ForegroundColorSpan(Pal.CORAL_STRONG), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                out.setSpan(RelativeSizeSpan(0.92f), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            last = m.range.last + 1
        }
        out.append(line.substring(last).replace("**", ""))
    }

    // Bảng màu giống chủ đề Dark+ của VS Code.
    private val CODE_BG = android.graphics.Color.parseColor("#1E1E1E")
    private val CODE_TEXT = android.graphics.Color.parseColor("#D4D4D4")
    private val CODE_LABEL = android.graphics.Color.parseColor("#9CDCFE")
    private val TOKEN_COLORS = mapOf(
        CodeHighlighter.Kind.KEYWORD to android.graphics.Color.parseColor("#569CD6"),
        CodeHighlighter.Kind.STRING to android.graphics.Color.parseColor("#CE9178"),
        CodeHighlighter.Kind.NUMBER to android.graphics.Color.parseColor("#B5CEA8"),
        CodeHighlighter.Kind.COMMENT to android.graphics.Color.parseColor("#6A9955"),
        CodeHighlighter.Kind.FUNCTION to android.graphics.Color.parseColor("#DCDCAA"),
        CodeHighlighter.Kind.TYPE to android.graphics.Color.parseColor("#4EC9B0")
    )
    /** Từ khóa điều khiển luồng tô tím như VS Code. */
    private val CONTROL_COLOR = android.graphics.Color.parseColor("#C586C0")
    private val CONTROL_WORDS = setOf(
        "if", "elif", "else", "for", "while", "do", "return", "break", "continue", "switch", "case", "default",
        "try", "catch", "except", "finally", "throw", "raise", "yield", "await", "when", "goto", "import", "from"
    )

    /** Tô màu bằng bộ tách code dùng chung của app ([CodeHighlighter]), bảng màu Dark+. */
    private fun highlight(code: AnswerMedia.Media.Code): SpannableStringBuilder {
        val out = SpannableStringBuilder(code.code)
        CodeHighlighter.highlight(code.code, code.language).forEach { t ->
            val color = if (t.kind == CodeHighlighter.Kind.KEYWORD && code.code.substring(t.start, t.end) in CONTROL_WORDS) {
                CONTROL_COLOR
            } else {
                TOKEN_COLORS.getValue(t.kind)
            }
            out.setSpan(ForegroundColorSpan(color), t.start, t.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (t.kind == CodeHighlighter.Kind.COMMENT) {
                out.setSpan(StyleSpan(Typeface.ITALIC), t.start, t.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return out
    }

    /** Thẻ code: nhãn ngôn ngữ + nút "Sao chép", mã tô màu kiểu VS Code, giữ thụt lề, cuộn ngang khi dòng dài. */
    fun codeCard(ctx: Context, code: AnswerMedia.Media.Code): View {
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 12 * density
                setColor(CODE_BG)
            }
            setPadding(dp(12), dp(8), dp(12), dp(12))
        }
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(ctx).apply {
            text = code.language.ifBlank { "code" }.uppercase()
            setTextColor(CODE_LABEL)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(ctx).apply {
            text = "Sao chép"
            setTextColor(CODE_LABEL)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(8), dp(4), 0, dp(4))
            setOnClickListener {
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                    ?.setPrimaryClip(ClipData.newPlainText("code", code.code))
                Toast.makeText(ctx, "Đã sao chép code", Toast.LENGTH_SHORT).show()
            }
        })
        card.addView(header)
        val scroller = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
            }
        }
        scroller.addView(TextView(ctx).apply {
            text = highlight(code)
            typeface = Typeface.MONOSPACE
            setTextColor(CODE_TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setLineSpacing(3 * density, 1f)
            setHorizontallyScrolling(true)
            setTextIsSelectable(true)
        })
        card.addView(scroller)
        return card
    }
}
