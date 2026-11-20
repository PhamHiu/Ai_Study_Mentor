package com.aistudymentor.ui.chat

import android.content.Context
import com.aistudymentor.utils.Pal
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.sin

/**
 * Chỉ báo "AI đang suy nghĩ" trong màn Chat (`layoutAiThinking`; Chủ: B):
 * 3 chấm teal nhấp nhô theo sóng, có quầng sáng — thay cho vòng xoay mặc định của Material.
 * Chỉ chạy khi đang hiển thị (tự dừng khi ẩn / rời màn hình).
 */
class AiThinkingDotsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val dotRadius = 3.2f * density
    private val gap = 5f * density
    private val dotColor = com.aistudymentor.utils.ThemeColors.getColor(context, com.aistudymentor.R.color.teal)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val startNanos = System.nanoTime()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = (dotRadius * 2 * 3 + gap * 2 + dotRadius * 4).toInt() + paddingLeft + paddingRight
        val h = (dotRadius * 6).toInt() + paddingTop + paddingBottom
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val t = (System.nanoTime() - startNanos) / 1e9f
        val cy = height / 2f
        val totalW = dotRadius * 6 + gap * 2
        var cx = (width - totalW) / 2f + dotRadius
        for (i in 0 until 3) {
            // Sóng lệch pha 0,18s giữa các chấm: nảy lên + sáng hơn ở đỉnh sóng
            val wave = ((sin((t - i * 0.18f) * 2f * PI.toFloat() / 1.1f) + 1f) / 2f)
            val y = cy - wave * dotRadius * 1.3f
            val r = dotRadius * (0.75f + 0.25f * wave)
            glowPaint.color = Color.argb((60 * wave).toInt(), Color.red(dotColor), Color.green(dotColor), Color.blue(dotColor))
            canvas.drawCircle(cx, y, r * 2.4f, glowPaint)
            dotPaint.alpha = (140 + 115 * wave).toInt()
            canvas.drawCircle(cx, y, r, dotPaint)
            cx += dotRadius * 2 + gap
        }
        if (isShown) postInvalidateOnAnimation()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) postInvalidateOnAnimation()
    }
}
