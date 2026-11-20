package com.aistudymentor.ui.auth

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.aistudymentor.R

/**
 * 6 ô hiển thị mã OTP (prototype v4.3 `.au-otp`). Chỉ vẽ, không nhận chữ: ô nhập thật là EditText trong suốt
 * phủ lên trên (Fragment gọi [setCode] mỗi khi gõ). Ô kế tiếp cần gõ có viền teal nhạt.
 */
class OtpBoxesView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private var code = ""
    private val density = resources.displayMetrics.density
    private val gap = 8 * density
    private val radius = 15 * density
    private val rect = RectF()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, R.color.au_field) }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = density; color = ContextCompat.getColor(context, R.color.au_line)
    }
    private val focusStroke = Paint(stroke).apply {
        strokeWidth = 1.5f * density; color = ContextCompat.getColor(context, R.color.au_focus)
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.au_ink)
        textSize = 24 * resources.displayMetrics.scaledDensity
        typeface = Typeface.DEFAULT_BOLD            // tạm dùng tới khi font Google tải xong
        textAlign = Paint.Align.CENTER
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO     // EditText phía trên đã có mô tả
        // Quy chuẩn font: số trong ô = Be Vietnam Pro 700 (tải bất đồng bộ, lỗi thì giữ font hệ thống)
        if (!isInEditMode) ResourcesCompat.getFont(context, R.font.be_vietnam_pro_bold, object : ResourcesCompat.FontCallback() {
            override fun onFontRetrieved(typeface: Typeface) { text.typeface = typeface; invalidate() }
            override fun onFontRetrievalFailed(reason: Int) = Unit
        }, null)
    }

    fun setCode(value: String) {
        code = value.take(BOXES)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = (width - gap * (BOXES - 1)) / BOXES
        val baseline = height / 2f - (text.descent() + text.ascent()) / 2f
        for (i in 0 until BOXES) {
            val left = i * (w + gap)
            rect.set(left + density / 2, density / 2, left + w - density / 2, height - density / 2)
            canvas.drawRoundRect(rect, radius, radius, fill)
            canvas.drawRoundRect(rect, radius, radius, if (i == code.length) focusStroke else stroke)
            code.getOrNull(i)?.let { canvas.drawText(it.toString(), left + w / 2, baseline, text) }
        }
    }

    private companion object {
        const val BOXES = 6
    }
}
