package com.aistudymentor.ui.common

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import androidx.core.view.isVisible
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Thanh điều hướng phong cách "Neon Wave Arch Navigation Bar":
 * - Nền viên thuốc màu XANH TRONG NHƯ THẠCH (Translucent Emerald-Teal Jelly Glass).
 * - Đường dây đèn Neon màu VÀNG WEB ADMIN (--sun: #FBBF24 / #FDE047 / #FEF08A) chạy dọc sát mép dưới
 *   và UỐN CONG LÊN THÀNH VÒM CHUÔNG TRÒN RỘNG ôm vòng qua phía trên icon của tab đang chọn.
 * - Khi di chuột (Hover) hoặc miết/di ngón tay (Touch Drag) ngang qua thanh điều hướng:
 *   vòm chuông vàng và chấm sáng vàng trượt mượt theo con trỏ chuột / ngón tay theo thời gian thực,
 *   đồng thời icon dưới ngón tay/con trỏ nhô nhẹ lên đón.
 * - Khi bấm chọn (Click / Tap): icon của tab đó BẬT NẢY LÊN (Spring Pop) rồi đi vào chức năng đó.
 */
class SpotlightBottomNavigationView(context: Context, attrs: AttributeSet) :
    BottomNavigationView(context, attrs) {

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val pillSideMargin = 10f * density
    private val pillInnerPad = 18f * density
    private val pillTopMargin = 6f * density
    private val pillBottomExtra = 8f * density
    private val pillFixedHeight = 64f * density

    private val pillRect = RectF()
    private val sheenRect = RectF()
    private val pillPath = Path()
    private val waveLinePath = Path()
    private val archFillPath = Path()

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val jellyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val jellyTopSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val jellyBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.15f * density
    }
    private val archFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val archHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private var center = Float.NaN
    private var startCenter = Float.NaN
    private var target = Float.NaN
    private var slideFraction = 1f
    private var slotWidth = 64f * density
    private var lastAnimatedId: Int = View.NO_ID

    // Trạng thái di chuột (Hover) hoặc miết tay (Touch Drag) trực tiếp trên thanh điều hướng
    private var isPointerTracking = false
    private var isTouchDragging = false
    private var touchDownX = 0f
    private var hoveredOrDraggedTabId: Int = View.NO_ID

    private val slide = ValueAnimator().apply {
        duration = 390L
        interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
        addUpdateListener { anim ->
            center = anim.animatedValue as Float
            slideFraction = anim.animatedFraction
            invalidate()
        }
    }

    init {
        isItemActiveIndicatorEnabled = false
        background = null
        itemRippleColor = ColorStateList.valueOf(Color.TRANSPARENT)

        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        val iconColors = intArrayOf(
            Color.parseColor("#FFFBEB"),
            Color.parseColor("#D9ECFEF9")
        )
        val textColors = intArrayOf(
            Color.parseColor("#FEF08A"),
            Color.parseColor("#C8E6FAF5")
        )
        itemIconTintList = ColorStateList(states, iconColors)
        itemTextColor = ColorStateList(states, textColors)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val totalW = MeasureSpec.getSize(widthMeasureSpec)
        val totalH = (pillTopMargin + pillFixedHeight + paddingBottom + pillBottomExtra).toInt()

        val sideInset = (pillSideMargin + pillInnerPad).toInt()
        val menuW = (totalW - sideInset * 2).coerceAtLeast(0)
        val menuH = pillFixedHeight.toInt()

        val menuView = getChildAt(0) as? ViewGroup
        if (menuView != null && menuW > 0) {
            menuView.measure(
                MeasureSpec.makeMeasureSpec(menuW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(menuH, MeasureSpec.EXACTLY)
            )
            var visibleCount = 0
            for (i in 0 until menuView.childCount) {
                if (menuView.getChildAt(i).isVisible) visibleCount++
            }
            if (visibleCount > 0) {
                val exactChildW = menuW / visibleCount
                slotWidth = menuW.toFloat() / visibleCount
                for (i in 0 until menuView.childCount) {
                    val child = menuView.getChildAt(i)
                    if (!child.isVisible) continue
                    child.measure(
                        MeasureSpec.makeMeasureSpec(exactChildW, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(menuH, MeasureSpec.EXACTLY)
                    )
                }
            }
        }
        setMeasuredDimension(totalW, totalH)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val totalW = right - left
        val sideInset = (pillSideMargin + pillInnerPad).toInt()
        val menuW = (totalW - sideInset * 2).coerceAtLeast(0)
        val menuTop = pillTopMargin.toInt()
        val menuH = pillFixedHeight.toInt()

        val menuView = getChildAt(0) as? ViewGroup
        if (menuView != null) {
            menuView.layout(sideInset, menuTop, sideInset + menuW, menuTop + menuH)

            val visibleChildren = getVisibleTabViews()
            val count = visibleChildren.size
            if (count > 0) {
                val stepW = menuW.toFloat() / count
                slotWidth = stepW
                for (i in 0 until count) {
                    val cLeft = (i * stepW).toInt()
                    val cRight = ((i + 1) * stepW).toInt()
                    val cWidth = (cRight - cLeft).coerceAtLeast(0)
                    visibleChildren[i].measure(
                        MeasureSpec.makeMeasureSpec(cWidth, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(menuH, MeasureSpec.EXACTLY)
                    )
                    visibleChildren[i].layout(cLeft, 0, cRight, menuH)
                }
            }
        }
        if (!isPointerTracking) {
            showSpotlight(selectedItemId, animate = false)
        }
    }

    private fun getVisibleTabViews(): List<View> {
        val menuView = getChildAt(0) as? ViewGroup ?: return emptyList()
        val list = ArrayList<View>(menuView.childCount)
        for (i in 0 until menuView.childCount) {
            val child = menuView.getChildAt(i)
            if (child.isVisible) list.add(child)
        }
        return list
    }

    private fun resolveItemCenterX(itemId: Int): Float? {
        val visibleChildren = getVisibleTabViews()
        val idx = visibleChildren.indexOfFirst { it.id == itemId }
        if (idx < 0 || visibleChildren.isEmpty()) return null

        val sideInset = pillSideMargin + pillInnerPad
        val menuW = (width - sideInset * 2f).coerceAtLeast(0f)
        val stepW = menuW / visibleChildren.size
        slotWidth = stepW
        return sideInset + (idx + 0.5f) * stepW
    }

    /** Tìm tab tương ứng với tọa độ X của con trỏ chuột hoặc ngón tay. */
    private fun findTabIdAtX(rawX: Float): Int {
        val visibleChildren = getVisibleTabViews()
        if (visibleChildren.isEmpty()) return View.NO_ID
        val sideInset = pillSideMargin + pillInnerPad
        val menuW = (width - sideInset * 2f).coerceAtLeast(1f)
        val stepW = menuW / visibleChildren.size
        val idx = ((rawX - sideInset) / stepW).toInt().coerceIn(0, visibleChildren.size - 1)
        return visibleChildren[idx].id
    }

    /** Giới hạn tọa độ X của vòm chuông trong phạm vi từ tâm nút đầu đến tâm nút cuối. */
    private fun clampPointerCenterX(rawX: Float): Float {
        val visibleChildren = getVisibleTabViews()
        if (visibleChildren.isEmpty()) return rawX
        val sideInset = pillSideMargin + pillInnerPad
        val menuW = (width - sideInset * 2f).coerceAtLeast(1f)
        val stepW = menuW / visibleChildren.size
        val minCenter = sideInset + 0.5f * stepW
        val maxCenter = sideInset + (visibleChildren.size - 0.5f) * stepW
        return rawX.coerceIn(minCenter, maxCenter)
    }

    /**
     * Khi di chuột (Hover) trên máy ảo / PC: vòm chuông vàng chạy mượt theo con trỏ chuột
     * và icon dưới con trỏ chuột nhô lên tương tác.
     */
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER,
            MotionEvent.ACTION_HOVER_MOVE -> {
                isPointerTracking = true
                slide.cancel()
                val clampedX = clampPointerCenterX(event.x)
                center = if (center.isFinite()) center + (clampedX - center) * 0.48f else clampedX
                target = clampedX
                val hitId = findTabIdAtX(event.x)
                if (hitId != hoveredOrDraggedTabId) {
                    hoveredOrDraggedTabId = hitId
                    animateTabItems(hitId, animate = true, popSelected = false)
                }
                invalidate()
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                isPointerTracking = false
                hoveredOrDraggedTabId = View.NO_ID
                target = Float.NaN
                showSpotlight(selectedItemId, animate = true, popIcon = false)
            }
        }
        return super.dispatchGenericMotionEvent(event)
    }

    /**
     * Khi chạm hoặc miết ngón tay ngang thanh điều hướng:
     * - Khi miết (ACTION_MOVE): vòm chuông vàng trượt trực tiếp theo ngón tay và nâng icon dưới ngón tay lên.
     * - Khi thả tay (ACTION_UP): icon của tab tại điểm thả BẬT NẢY LÊN (Spring Pop) và kích hoạt chuyển sang tab đó.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.x
                isTouchDragging = false
                val hitId = findTabIdAtX(event.x)
                if (hitId != View.NO_ID) {
                    hoveredOrDraggedTabId = hitId
                    // Trượt vòm đèn về phía nút vừa chạm ngay lập tức
                    resolveItemCenterX(hitId)?.let { destX ->
                        animateArchTo(destX)
                    }
                    animateTabItems(hitId, animate = true, popSelected = true)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isTouchDragging && abs(event.x - touchDownX) > touchSlop * 0.6f) {
                    isTouchDragging = true
                    isPointerTracking = true
                    slide.cancel()
                }
                if (isTouchDragging) {
                    val clampedX = clampPointerCenterX(event.x)
                    center = clampedX
                    target = clampedX
                    val hitId = findTabIdAtX(event.x)
                    if (hitId != View.NO_ID && hitId != hoveredOrDraggedTabId) {
                        hoveredOrDraggedTabId = hitId
                        animateTabItems(hitId, animate = true, popSelected = false)
                    }
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                val hitId = findTabIdAtX(event.x)
                val wasDragging = isTouchDragging
                isTouchDragging = false
                isPointerTracking = false
                hoveredOrDraggedTabId = View.NO_ID
                if (wasDragging && hitId != View.NO_ID) {
                    target = Float.NaN
                    if (selectedItemId != hitId) {
                        selectedItemId = hitId
                    } else {
                        showSpotlight(hitId, animate = true, popIcon = true)
                    }
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                isTouchDragging = false
                isPointerTracking = false
                hoveredOrDraggedTabId = View.NO_ID
                target = Float.NaN
                showSpotlight(selectedItemId, animate = true, popIcon = false)
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun animateArchTo(next: Float) {
        if (next == target && slide.isRunning) return
        slide.cancel()
        target = next
        if (center.isFinite() && ValueAnimator.areAnimatorsEnabled()) {
            startCenter = center
            slideFraction = 0f
            slide.setFloatValues(center, next)
            slide.start()
        } else {
            startCenter = next
            center = next
            slideFraction = 1f
            invalidate()
        }
    }

    fun showSpotlight(itemId: Int, animate: Boolean, popIcon: Boolean = animate) {
        val next = resolveItemCenterX(itemId) ?: return

        if (itemId != lastAnimatedId || popIcon) {
            lastAnimatedId = itemId
            animateTabItems(itemId, animate = animate, popSelected = popIcon)
        }

        if (next == target && !slide.isRunning) return
        slide.cancel()
        target = next
        if (animate && center.isFinite() && ValueAnimator.areAnimatorsEnabled()) {
            startCenter = center
            slideFraction = 0f
            slide.setFloatValues(center, next)
            slide.start()
        } else {
            startCenter = next
            center = next
            slideFraction = 1f
            invalidate()
        }
    }

    /**
     * Hiệu ứng bật nảy Icon (Spring Pop-Up) khi chạm/chọn tab:
     * - Khi [popSelected] = true (người dùng bấm vào tab): icon BẬT LÊN cao (-6.2dp, phóng 1.24x) rồi đàn hồi
     *   về vị trí đỉnh vòm chuông (-3.4dp, 1.08x) cực kỳ sống động trước khi vào chức năng.
     */
    private fun animateTabItems(selectedId: Int, animate: Boolean, popSelected: Boolean) {
        val menuView = getChildAt(0) as? ViewGroup ?: return
        val settledLiftPx = -3.4f * density
        val popPeakLiftPx = -6.4f * density

        for (i in 0 until menuView.childCount) {
            val child = menuView.getChildAt(i) ?: continue
            val isSelected = child.id == selectedId
            val iconView = child.findViewById<View>(com.google.android.material.R.id.navigation_bar_item_icon_view)
            val targetIconY = if (isSelected) settledLiftPx else 0f
            val targetIconScale = if (isSelected) 1.08f else 1.0f

            if (iconView != null) {
                iconView.animate().cancel()
                if (animate && ValueAnimator.areAnimatorsEnabled()) {
                    if (isSelected && popSelected) {
                        // Bước 1: Bật vọt lên cao
                        iconView.animate()
                            .translationY(popPeakLiftPx)
                            .scaleX(1.24f)
                            .scaleY(1.24f)
                            .setDuration(150L)
                            .setInterpolator(DecelerateInterpolator())
                            .withEndAction {
                                // Bước 2: Đàn hồi êm về vị trí trong vòm chuông
                                iconView.animate()
                                    .translationY(settledLiftPx)
                                    .scaleX(targetIconScale)
                                    .scaleY(targetIconScale)
                                    .setDuration(230L)
                                    .setInterpolator(OvershootInterpolator(2.2f))
                                    .start()
                            }
                            .start()
                    } else {
                        iconView.animate()
                            .translationY(targetIconY)
                            .scaleX(targetIconScale)
                            .scaleY(targetIconScale)
                            .setDuration(if (isSelected) 320L else 220L)
                            .setInterpolator(
                                if (isSelected) OvershootInterpolator(1.9f)
                                else DecelerateInterpolator()
                            )
                            .start()
                    }
                } else {
                    iconView.translationY = targetIconY
                    iconView.scaleX = targetIconScale
                    iconView.scaleY = targetIconScale
                }
            }
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) {
            super.dispatchDraw(canvas)
            return
        }

        pillRect.set(
            pillSideMargin,
            pillTopMargin,
            w - pillSideMargin,
            pillTopMargin + pillFixedHeight
        )
        val pillH = pillRect.height()
        val radius = pillH * 0.45f

        // 1. Bóng đổ mềm bên dưới viên thuốc
        shadowPaint.shader = LinearGradient(
            0f, pillRect.top, 0f, pillRect.bottom + 6f * density,
            Color.argb(24, 9, 105, 96),
            Color.argb(95, 5, 68, 62),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(
            pillRect.left + 2f * density,
            pillRect.top + 3.5f * density,
            pillRect.right - 2f * density,
            pillRect.bottom + 3.5f * density,
            radius,
            radius,
            shadowPaint
        )

        // 2. NỀN VIÊN THUỐC MÀU XANH TRONG NHƯ THẠCH (Translucent Emerald-Teal Jelly)
        jellyFillPaint.shader = LinearGradient(
            0f, pillRect.top, 0f, pillRect.bottom,
            intArrayOf(
                Color.argb(182, 16, 138, 127),
                Color.argb(198, 10, 108, 99),
                Color.argb(216, 6, 82, 76)
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(pillRect, radius, radius, jellyFillPaint)

        // Lớp bóng kính thạch ở nửa vòm trên
        sheenRect.set(
            pillRect.left + 3f * density,
            pillRect.top + 1.2f * density,
            pillRect.right - 3f * density,
            pillRect.top + pillH * 0.44f
        )
        jellyTopSheenPaint.shader = LinearGradient(
            0f, sheenRect.top, 0f, sheenRect.bottom,
            intArrayOf(
                Color.argb(80, 236, 253, 245),
                Color.argb(22, 167, 243, 208),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(sheenRect, radius, radius * 0.7f, jellyTopSheenPaint)

        // Viền pha lê mảnh bao quanh viên thạch
        jellyBorderPaint.shader = LinearGradient(
            0f, pillRect.top, 0f, pillRect.bottom,
            intArrayOf(
                Color.argb(130, 204, 251, 241),
                Color.argb(55, 94, 234, 212),
                Color.argb(80, 45, 212, 191)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        val halfBorder = jellyBorderPaint.strokeWidth / 2f
        canvas.drawRoundRect(
            pillRect.left + halfBorder,
            pillRect.top + halfBorder,
            pillRect.right - halfBorder,
            pillRect.bottom - halfBorder,
            radius,
            radius,
            jellyBorderPaint
        )

        // 3. ĐƯỜNG SÓNG NEON VÀNG CHẠY DƯỚI ĐÁY & UỐN VÒM CHUÔNG TRÒN RỘNG QUA ĐẦU ICON
        if (center.isFinite()) {
            val inMotion = slide.isRunning && startCenter.isFinite()
            val motionBell = if (inMotion) sin(slideFraction * PI.toFloat()) else 0f
            val travelDelta = if (inMotion) (target - startCenter) else 0f
            val stretch = 1f + (abs(travelDelta) / (w.coerceAtLeast(1f))) * 0.25f * motionBell
            val peakLean = -travelDelta * 0.06f * motionBell

            val baseArchHalfW = (slotWidth * 0.74f).coerceIn(42f * density, 52f * density)
            val archHalfW = baseArchHalfW * stretch
            val baseLineY = pillRect.bottom - 2.2f * density
            val archPeakY = pillRect.top + 3.2f * density

            val lineStartX = pillRect.left + radius * 0.25f
            val lineEndX = pillRect.right - radius * 0.25f
            val leftFootX = center - archHalfW
            val rightFootX = center + archHalfW
            val peakX = center + peakLean

            val footCtrlOffset = archHalfW * 0.52f
            val domeCtrlOffset = archHalfW * 0.62f

            pillPath.reset()
            pillPath.addRoundRect(pillRect, radius, radius, Path.Direction.CW)

            canvas.save()
            canvas.clipPath(pillPath)

            archFillPath.reset()
            archFillPath.moveTo(leftFootX, baseLineY)
            archFillPath.cubicTo(
                leftFootX + footCtrlOffset, baseLineY,
                peakX - domeCtrlOffset, archPeakY,
                peakX, archPeakY
            )
            archFillPath.cubicTo(
                peakX + domeCtrlOffset, archPeakY,
                rightFootX - footCtrlOffset, baseLineY,
                rightFootX, baseLineY
            )
            archFillPath.close()

            // Quầng sáng vòm vàng êm dịu (đã bỏ hoàn toàn sợi chỉ viền vàng theo yêu cầu)
            archFillPaint.shader = LinearGradient(
                peakX, archPeakY, peakX, baseLineY,
                intArrayOf(
                    Color.argb(95, 254, 240, 138),
                    Color.argb(45, 251, 191, 36),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(archFillPath, archFillPaint)

            val haloR = baseArchHalfW * 0.85f
            val haloY = pillRect.top + pillH * 0.42f
            archHaloPaint.shader = RadialGradient(
                peakX, haloY, haloR,
                intArrayOf(
                    Color.argb(85, 254, 240, 138),
                    Color.argb(30, 251, 191, 36),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.6f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(peakX, haloY, haloR, archHaloPaint)

            canvas.restore()
        }

        // 4. Vẽ 5 icon và chữ của các tab lên trên cùng
        super.dispatchDraw(canvas)
    }
}
