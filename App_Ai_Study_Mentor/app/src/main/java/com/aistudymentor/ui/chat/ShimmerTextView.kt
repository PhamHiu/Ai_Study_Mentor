package com.aistudymentor.ui.chat

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView

/**
 * Chữ có vệt sáng chạy ngang (hiệu ứng "shimmer") — dùng cho dòng trạng thái "Đang phân tích câu hỏi…" (Chủ: B).
 * Màu nền chữ giữ nguyên `textColor`; vệt sáng là màu teal nhạt của app. Chỉ chạy khi đang hiển thị.
 */
class ShimmerTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatTextView(context, attrs) {

    private val shimmerMatrix = Matrix()
    private var shader: LinearGradient? = null
    private val startNanos = System.nanoTime()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val base = currentTextColor
        val highlight = com.aistudymentor.utils.ThemeColors.shimmerColor(context)
        shader = LinearGradient(
            0f, 0f, w.coerceAtLeast(1) * 0.6f, 0f,
            intArrayOf(base, highlight, base),
            floatArrayOf(0.35f, 0.5f, 0.65f),
            Shader.TileMode.CLAMP
        )
        paint.shader = shader
    }

    override fun onDraw(canvas: Canvas) {
        shader?.let {
            val t = ((System.nanoTime() - startNanos) / 1e9f) % CYCLE_SEC / CYCLE_SEC
            // Vệt sáng đi từ ngoài mép trái sang ngoài mép phải
            shimmerMatrix.setTranslate(-width * 0.6f + t * width * 1.6f, 0f)
            it.setLocalMatrix(shimmerMatrix)
        }
        super.onDraw(canvas)
        if (isShown) postInvalidateOnAnimation()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) postInvalidateOnAnimation()
    }

    private companion object {
        const val CYCLE_SEC = 1.6f
    }
}
