package com.aistudymentor.ui.auth

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.PathInterpolator
import androidx.core.content.ContextCompat
import com.aistudymentor.R

/**
 * Nền 4 vòng tròn của các màn auth (prototype v4.3 — `.au-bg`). Chỉ hiển thị, không có nghiệp vụ.
 * Mỗi màn gọi [show] với khóa của mình: vòng tròn bắt đầu ở vị trí của màn trước rồi trượt sang vị trí mới (0,9 giây).
 */
class AuthBackgroundView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paints = listOf(R.color.au_blob, R.color.au_blob_2, R.color.au_blob_3, R.color.au_blob_3).map {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, it) }
    }
    private var from = AuthBackgroundLayouts.layoutFor(lastKey)
    private var to = from
    private var progress = 1f
    private var animator: ValueAnimator? = null

    init {
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Chuyển nền sang bố cục của màn [key] (xem [AuthBackgroundLayouts]). */
    fun show(key: String) {
        animator?.cancel()
        from = current()
        to = AuthBackgroundLayouts.layoutFor(key)
        lastKey = key
        progress = 0f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DURATION_MS
            interpolator = PathInterpolator(0.22f, 0.8f, 0.26f, 1f)
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun current(): List<AuthBackgroundLayouts.Circle> = from.zip(to) { a, b ->
        AuthBackgroundLayouts.Circle(
            lerp(a.xPercent, b.xPercent), lerp(a.yPercent, b.yPercent), lerp(a.diameterDp, b.diameterDp)
        )
    }

    private fun lerp(a: Float, b: Float) = a + (b - a) * progress

    override fun onDraw(canvas: Canvas) {
        val density = resources.displayMetrics.density
        current().forEachIndexed { i, c ->
            canvas.drawCircle(width * c.xPercent / 100f, height * c.yPercent / 100f, c.diameterDp * density / 2f, paints[i])
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val DURATION_MS = 900L
        /** Khóa màn auth vừa hiển thị — màn sau trượt từ vị trí này. */
        var lastKey: String? = null
    }
}
