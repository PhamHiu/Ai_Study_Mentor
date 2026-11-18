package com.aistudymentor.ui.history

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.abs

/** Một bitmap có giới hạn kích thước; pan/pinch/double tap không giải mã lại tệp. */
class ZoomableAttachmentView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    AppCompatImageView(context, attrs) {
    private var zoom = 1f
    private var dx = 0f
    private var dy = 0f
    private val transform = Matrix()
    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            scaleTo(zoom * detector.scaleFactor, detector.focusX, detector.focusY)
            return true
        }
    })
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapConfirmed(e: MotionEvent) = performClick()
        override fun onDoubleTap(e: MotionEvent): Boolean {
            scaleTo(if (zoom > 1f) 1f else 2.5f, e.x, e.y)
            return true
        }
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (!pinch.isInProgress && zoom > 1f) { dx -= distanceX; dy -= distanceY; update() }
            return true
        }
    })
    init { scaleType = ScaleType.MATRIX; isClickable = true; isFocusable = true }
    fun show(bitmap: Bitmap?) { setImageBitmap(bitmap); resetZoom() }
    fun resetZoom() { zoom = 1f; dx = 0f; dy = 0f; update() }
    fun zoomBy(factor: Float) = scaleTo(zoom * factor, width / 2f, height / 2f)
    private fun scaleTo(value: Float, x: Float, y: Float) {
        val next = value.coerceIn(1f, 5f)
        val ratio = next / zoom
        dx = (dx - x + width / 2f) * ratio + x - width / 2f
        dy = (dy - y + height / 2f) * ratio + y - height / 2f
        zoom = next
        update()
    }
    private fun update() {
        val content = drawable ?: return
        if (width <= 0 || height <= 0 || content.intrinsicWidth <= 0 || content.intrinsicHeight <= 0) return
        val scale = minOf(width.toFloat() / content.intrinsicWidth, height.toFloat() / content.intrinsicHeight) * zoom
        val w = content.intrinsicWidth * scale
        val h = content.intrinsicHeight * scale
        dx = dx.coerceIn(-((w - width) / 2f).coerceAtLeast(0f), ((w - width) / 2f).coerceAtLeast(0f))
        dy = dy.coerceIn(-((h - height) / 2f).coerceAtLeast(0f), ((h - height) / 2f).coerceAtLeast(0f))
        transform.setScale(scale, scale)
        transform.postTranslate((width - w) / 2f + dx, (height - h) / 2f + dy)
        imageMatrix = transform
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w,h,oldw,oldh); update() }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        pinch.onTouchEvent(event)
        gestures.onTouchEvent(event)
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}
