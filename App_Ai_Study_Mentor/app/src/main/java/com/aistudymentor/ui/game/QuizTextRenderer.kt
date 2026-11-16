package com.aistudymentor.ui.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.LineBackgroundSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.TypefaceSpan
import com.aistudymentor.R
import com.aistudymentor.utils.CodeHighlighter
import com.aistudymentor.utils.QuizTextFormatter

/**
 * Vẽ nội dung câu hỏi / lựa chọn / đáp án / giải thích của nhóm Game thành chữ có kiểu (chỉ phục vụ UI). Chủ: C.
 *
 * Việc phân tích chữ nằm ở [QuizTextFormatter] (hàm thuần, có test); ở đây chỉ gán kiểu hiển thị:
 * - tiêu đề / nhãn: **đậm**, nội dung: thường;
 * - số mũ, chỉ số dưới: chữ nhỏ lệch dòng (vẽ bằng span ⇒ không phụ thuộc font có ký tự mũ hay không);
 * - code: font đơn cách (monospace) trên nền riêng, tô màu từ khóa / chuỗi / chú thích / số / tên hàm / kiểu.
 */
internal object QuizTextRenderer {

    private const val SCRIPT_SIZE = 0.72f
    private const val CODE_SIZE = 0.92f
    private const val CODE_PADDING_DP = 10

    /**
     * @param boldLabels `true` ⇒ nhãn ngắn đầu dòng (`Đáp án:`, `Giải thích:`) được tô đậm
     */
    fun render(context: Context, raw: String?, boldLabels: Boolean = true): CharSequence {
        val out = SpannableStringBuilder()
        appendFormatted(context, out, raw, boldLabels)
        return out
    }

    /** 1 lựa chọn trắc nghiệm: chữ cái (A, B…) đậm, nội dung thường. */
    fun renderOption(context: Context, letter: String, raw: String?): CharSequence {
        val out = SpannableStringBuilder()
        out.append(letter)
        out.setSpan(StyleSpan(Typeface.BOLD), 0, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        out.append("    ")
        appendFormatted(context, out, raw, boldLabels = false)
        return out
    }

    private fun appendFormatted(context: Context, out: SpannableStringBuilder, raw: String?, boldLabels: Boolean) {
        val blocks = QuizTextFormatter.format(raw, boldLabels)
        blocks.forEachIndexed { index, block ->
            if (index > 0) out.append("\n")
            when (block) {
                is QuizTextFormatter.Paragraph -> block.spans.forEach { appendSpan(context, out, it) }
                is QuizTextFormatter.CodeBlock -> {
                    // Khối code luôn bắt đầu ở đầu dòng (vd lựa chọn "A    <code>")
                    if (index == 0 && out.isNotEmpty()) out.append("\n")
                    appendCodeBlock(context, out, block)
                }
            }
        }
    }

    private fun appendSpan(context: Context, out: SpannableStringBuilder, span: QuizTextFormatter.Span) {
        val start = out.length
        out.append(span.text)
        val end = out.length
        if (start == end) return
        if (span.bold) out.mark(StyleSpan(Typeface.BOLD), start, end)
        if (span.code) {
            out.mark(TypefaceSpan("monospace"), start, end)
            out.mark(RelativeSizeSpan(CODE_SIZE), start, end)
            out.mark(BackgroundColorSpan(GameUi.color(context, R.color.game_code_bg)), start, end)
            out.mark(ForegroundColorSpan(GameUi.color(context, R.color.game_code_text)), start, end)
            highlight(context, out, span.text, "", start)
        }
        if (span.script != 0) {
            out.mark(if (span.script > 0) SuperscriptSpan() else SubscriptSpan(), start, end)
            out.mark(RelativeSizeSpan(SCRIPT_SIZE), start, end)
        }
    }

    private fun appendCodeBlock(context: Context, out: SpannableStringBuilder, block: QuizTextFormatter.CodeBlock) {
        val code = block.code.replace("\t", "    ")
        val start = out.length
        out.append(code)
        val end = out.length
        val padding = (CODE_PADDING_DP * context.resources.displayMetrics.density).toInt()
        out.mark(CodeBlockSpan(GameUi.color(context, R.color.game_code_bg), padding), start, end)
        out.mark(TypefaceSpan("monospace"), start, end)
        out.mark(RelativeSizeSpan(CODE_SIZE), start, end)
        out.mark(ForegroundColorSpan(GameUi.color(context, R.color.game_code_text)), start, end)
        highlight(context, out, code, block.language, start)
    }

    /** Tô màu từng phần của code; gán sau màu chữ chung nên được ưu tiên. */
    private fun highlight(context: Context, out: SpannableStringBuilder, code: String, language: String, offset: Int) {
        CodeHighlighter.highlight(code, language).forEach { token ->
            val color = when (token.kind) {
                CodeHighlighter.Kind.KEYWORD -> R.color.game_code_keyword
                CodeHighlighter.Kind.STRING -> R.color.game_code_string
                CodeHighlighter.Kind.COMMENT -> R.color.game_code_comment
                CodeHighlighter.Kind.NUMBER -> R.color.game_code_number
                CodeHighlighter.Kind.FUNCTION -> R.color.game_code_function
                CodeHighlighter.Kind.TYPE -> R.color.game_code_type
            }
            out.mark(ForegroundColorSpan(GameUi.color(context, color)), offset + token.start, offset + token.end)
            if (token.kind == CodeHighlighter.Kind.COMMENT) {
                out.mark(StyleSpan(Typeface.ITALIC), offset + token.start, offset + token.end)
            }
        }
    }

    private fun SpannableStringBuilder.mark(span: Any, start: Int, end: Int) =
        setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

    /** Nền của khối code: tô kín từng dòng từ mép trái tới mép phải ô chữ và lùi chữ vào [padding]. */
    private class CodeBlockSpan(private val color: Int, private val padding: Int) : LineBackgroundSpan, LeadingMarginSpan {

        override fun drawBackground(
            canvas: Canvas, paint: Paint, left: Int, right: Int, top: Int, baseline: Int, bottom: Int,
            text: CharSequence, start: Int, end: Int, lineNumber: Int
        ) {
            val oldColor = paint.color
            val oldStyle = paint.style
            paint.color = color
            paint.style = Paint.Style.FILL
            canvas.drawRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(), paint)
            paint.color = oldColor
            paint.style = oldStyle
        }

        override fun getLeadingMargin(first: Boolean): Int = padding

        override fun drawLeadingMargin(
            canvas: Canvas, paint: Paint, x: Int, dir: Int, top: Int, baseline: Int, bottom: Int,
            text: CharSequence, start: Int, end: Int, first: Boolean, layout: Layout
        ) = Unit
    }
}
