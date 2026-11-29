package com.aistudymentor.ui.chat

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Nhân vật Mascot "Chú Bò Sữa Chibi" (Bản đầu tiên nguyên gốc + Hiệu ứng bị đánh tự lành sau 2 giây):
 * - Tạo hình bò sữa chibi mũm mĩm (má phúng phính quả lê, thân nhỏ nhắn, sừng vàng kem nhỏ, tai cụp vẫy phập phồng,
 *   đốm bò sữa nâu, mõm hồng phấn 2 lỗ mũi, má hồng 3 gạch anime, vòng cổ xanh + chuông vàng lắc lư,
 *   2 móng bò nhỏ linh hoạt).
 * - Đầy đủ hoạt họa 60fps & biểu cảm sống động:
 *   + [Mood.WAVE]        : Vẫy móng chào, tai vẫy, chuông cổ lắc lư
 *   + [Mood.IDLE]        : Nhún thở, chớp mắt long lanh, vẫy tai nhẹ, liếc nhìn xung quanh
 *   + [Mood.LISTENING]   : Nhảy xuống bám 2 móng vào mép khung nhập, nhấp nhô đầu nhòm nhòm theo từng chữ gõ
 *   + [Mood.CURIOUS]     : Nghiêng đầu tò mò, mắt tròn xoe, miệng chữ "o", dấu "?" nảy bên tai
 *   + [Mood.THINKING]    : Móng trái chống má suy tư (giống img_cow_think), bong bóng "•••" & dấu "?"
 *   + [Mood.TALKING]     : Hai móng múa giảng bài, miệng mấp máy vui vẻ, sao lấp lánh bay ra
 *   + [Mood.HAPPY]       : Nhảy tưng ăn mừng, mắt cười vòng cung (^ ^), miệng cười khoe lưỡi hồng, sao lấp lánh
 *   + [Mood.WINK]        : Nháy mắt tinh nghịch ;), thả tim ♥ bay lên
 *   + [Mood.STAR_EYES]   : Mắt sáng hình ngôi sao vàng lấp lánh
 *   + [Mood.SLEEPY]      : Mắt nhắm (— —), bong bóng ngủ ở mũi phập phồng + chữ "Zzz" bay lên
 *   + [Mood.WORRIED]     : Mắt (> <), giọt mồ hôi xanh, 2 móng ôm má
 *   + [Mood.HURT]        : Khi bị chạm đánh -> kêu "Ui zia ui zia", sưng cục u, dán băng cá nhân, khóc huhu,
 *                          chắp 2 móng van xin; sau đúng 2 giây không động vào sẽ tự hết đau và vui vẻ trở lại!
 */
class AiBlobMascotView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Mood {
        WAVE,
        IDLE,
        LISTENING,
        CURIOUS,
        THINKING,
        TALKING,
        HAPPY,
        WINK,
        STAR_EYES,
        SLEEPY,
        WORRIED,
        HURT
    }

    var mood: Mood = Mood.WAVE
        private set

    /** Mức độ bị thương khi chạm liên tiếp (0 = bình thường, 1..6+ = đau nặng dần). Tự hết sau 2 giây. */
    var hurtLevel: Int = 0
        private set

    private var lastHurtAtMs: Long = 0L

    /** Hướng liếc ngang (-1f..1f) khi chú bò nhòm theo chữ người dùng đang gõ. */
    private var typingGazeX: Float = 0f
    private var lastTypingPokeMs: Long = 0L
    private var typingStepCount: Int = 0

    var onMascotTapped: ((Mood) -> Unit)? = null
    var onCowHurt: ((hurtLevel: Int) -> Unit)? = null
    var onCowHealed: (() -> Unit)? = null
    var onPlayfulMoodAutoChanged: ((Mood) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val startNanos = System.nanoTime()
    private var moodChangedAtMs = System.currentTimeMillis()
    private var lastInteractionMs = System.currentTimeMillis()

    // Chớp mắt tự nhiên
    private var nextBlinkAtMs = System.currentTimeMillis() + 1700L
    private var blinkStartMs = 0L
    private val blinkDurationMs = 160L

    // Liếc mắt ngẫu nhiên khi IDLE
    private var idleLookTargetX = 0f
    private var idleLookTargetY = 0f
    private var currentLookX = 0f
    private var currentLookY = 0f
    private var nextLookChangeMs = System.currentTimeMillis() + 2000L

    // Lực nảy jelly khi chạm hoặc khi nhảy xuống nhòm chữ
    private var tapBounceProgress = 0f
    private var peekRiseProgress = 1f
    private var stepHopProgress = 0f

    private val outlineColor = Color.parseColor("#3B231E")
    private val spotColor = Color.parseColor("#6E473B")
    private val darkSpotColor = Color.parseColor("#4A2E26")
    private val hornColor = Color.parseColor("#F5C693")
    private val hornShadeColor = Color.parseColor("#D99B66")
    private val earInnerColor = Color.parseColor("#F9B4C2")
    private val snoutColor = Color.parseColor("#FCD5DF")
    private val nostrilColor = Color.parseColor("#4A2521")
    private val blushColor = Color.argb(135, 255, 130, 150)
    private val blushLineColor = Color.argb(180, 244, 95, 125)
    private val collarColor = Color.parseColor("#38BDF8")
    private val bellColor = Color.parseColor("#FBBF24")
    private val bellDarkColor = Color.parseColor("#B45309")
    private val hoofColor = Color.parseColor("#543832")

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val headGradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = outlineColor
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val featureStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = outlineColor
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPropPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val rect = RectF()
    private val path = Path()
    private val clipHeadPath = Path()

    init {
        isClickable = true
        isFocusable = true
        playPeekEntrance()
    }

    /** Hiệu ứng chú bò nhảy phốc lên khi xuất hiện. */
    fun playPeekEntrance() {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 580L
            interpolator = OvershootInterpolator(1.5f)
            addUpdateListener {
                peekRiseProgress = (it.animatedValue as Float).coerceIn(0f, 1.18f)
                invalidate()
            }
            start()
        }
    }

    fun setMood(newMood: Mood, forceBounce: Boolean = false) {
        if (newMood != Mood.SLEEPY) {
            lastInteractionMs = System.currentTimeMillis()
        }
        // Nếu đang bị đau trong vòng 2 giây thì giữ trạng thái HURT
        if (hurtLevel > 0 && newMood != Mood.HURT && !forceBounce &&
            (System.currentTimeMillis() - lastHurtAtMs) < 2000L
        ) {
            return
        }
        if (newMood != Mood.HURT) {
            hurtLevel = 0
        }
        if (mood == newMood && !forceBounce) return
        mood = newMood
        moodChangedAtMs = System.currentTimeMillis()
        if (forceBounce || newMood == Mood.HAPPY || newMood == Mood.WAVE ||
            newMood == Mood.WINK || newMood == Mood.STAR_EYES || newMood == Mood.LISTENING || newMood == Mood.HURT
        ) {
            triggerBounce()
        }
        invalidate()
    }

    /**
     * Gọi mỗi khi học sinh gõ chữ: chú bò nhấp nhô đầu nhòm xuống ô chữ,
     * mắt đảo theo từng ký tự và nhún nhảy theo nhịp gõ phím.
     */
    fun onUserTyping(textLength: Int) {
        val now = System.currentTimeMillis()
        lastInteractionMs = now
        lastTypingPokeMs = now
        typingStepCount = textLength
        typingGazeX = ((textLength % 26) / 26f) * 1.6f - 0.8f
        if (hurtLevel > 0) {
            hurtLevel = 0
        }
        if (mood != Mood.LISTENING) {
            mood = Mood.LISTENING
            moodChangedAtMs = now
            triggerBounce()
        } else {
            stepHopProgress = 1f
        }
        invalidate()
    }

    /** Khi người dùng chạm vào một khu vực (nút +, nút phong cách, ô nhập) ⇒ chú bò hướng mắt và nhảy nhẹ về phía đó. */
    fun lookTowards(normX: Float, newMood: Mood = Mood.CURIOUS) {
        lastInteractionMs = System.currentTimeMillis()
        typingGazeX = normX.coerceIn(-1f, 1f)
        setMood(newMood, forceBounce = true)
    }

    fun triggerBounce() {
        ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 500L
            addUpdateListener {
                tapBounceProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            performClick()
            return true
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        val now = System.currentTimeMillis()
        lastInteractionMs = now
        hurtLevel = if (now - lastHurtAtMs > 2500L) 1 else (hurtLevel + 1).coerceAtMost(8)
        lastHurtAtMs = now
        mood = Mood.HURT
        moodChangedAtMs = now
        triggerBounce()
        onCowHurt?.invoke(hurtLevel)
        onMascotTapped?.invoke(mood)
        invalidate()
        return true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val defW = (88 * density).toInt()
        val defH = (78 * density).toInt()
        setMeasuredDimension(resolveSize(defW, widthMeasureSpec), resolveSize(defH, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = System.currentTimeMillis()
        val t = (System.nanoTime() - startNanos) / 1e9f

        // Giảm dần nhịp nhún gõ phím
        if (stepHopProgress > 0.01f) {
            stepHopProgress = (stepHopProgress * 0.82f).coerceAtLeast(0f)
        }

        // Sau đúng 2 giây không động vào khi bị đánh -> tự hết đau và chuyển sang biểu cảm vui vẻ!
        if (hurtLevel > 0 && now - lastHurtAtMs >= 2000L) {
            hurtLevel = 0
            val cycle = listOf(Mood.HAPPY, Mood.WINK, Mood.STAR_EYES, Mood.WAVE)
            mood = cycle[Random.nextInt(cycle.size)]
            moodChangedAtMs = now
            lastInteractionMs = now
            triggerBounce()
            onCowHealed?.invoke()
        }

        // Sau 5 giây không làm gì (trừ lúc AI đang THINKING hoặc TALKING) -> chú bò tự động ngủ gật (SLEEPY)!
        if (hurtLevel == 0 && mood != Mood.SLEEPY && mood != Mood.THINKING && mood != Mood.TALKING &&
            now - lastInteractionMs >= 5000L
        ) {
            mood = Mood.SLEEPY
            moodChangedAtMs = now
            onPlayfulMoodAutoChanged?.invoke(Mood.SLEEPY)
        }

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val baseR = minOf(w * 0.30f, h * 0.33f)
        val strokeW = (baseR * 0.085f).coerceAtLeast(1.4f * density)
        outlinePaint.strokeWidth = strokeW
        featureStrokePaint.strokeWidth = strokeW * 0.95f

        val centerX = w * 0.50f
        val groundY = h * 0.89f

        var bobY = 0f
        var squashX = 1f
        var squashY = 1f
        var tiltDeg = 0f
        var earFlapDeg = 0f

        when (mood) {
            Mood.HURT -> {
                val shiver = sin(t * 32f)
                val hop = abs(sin(t * 10f))
                bobY = -hop * baseR * 0.12f
                squashX = 1.04f - 0.03f * hop
                squashY = 0.96f + 0.03f * hop
                tiltDeg = shiver * (4.5f + hurtLevel.coerceAtMost(5) * 0.8f)
                earFlapDeg = -14f + shiver * 8f
            }
            Mood.WAVE -> {
                val hop = abs(sin(t * 4.2f))
                bobY = -hop * baseR * 0.15f
                squashX = 1f - 0.03f * hop
                squashY = 1f + 0.03f * hop
                tiltDeg = sin(t * 4.2f) * 6f
                earFlapDeg = sin(t * 8.4f) * 12f
            }
            Mood.IDLE -> {
                val breath = sin(t * 2.4f)
                bobY = -((breath + 1f) * 0.5f) * baseR * 0.08f
                squashX = 1f - 0.025f * breath
                squashY = 1f + 0.025f * breath
                tiltDeg = sin(t * 1.3f) * 2.5f
                earFlapDeg = sin(t * 2.4f) * 5f
            }
            Mood.LISTENING -> {
                // Nhảy xuống sát mép dưới và nhấp nhô đầu nhòm nhòm vào câu người dùng đang gõ!
                val peekBob = sin(t * 8.5f)
                val typingActive = (now - lastTypingPokeMs) < 350L
                val hopImpulse = stepHopProgress * baseR * 0.14f
                bobY = baseR * 0.14f + peekBob * baseR * 0.07f - hopImpulse
                squashX = 1.04f + (if (typingActive) 0.03f * peekBob else 0f)
                squashY = 0.96f - (if (typingActive) 0.03f * peekBob else 0f)
                tiltDeg = typingGazeX * 8f + sin(t * 7f) * 4.5f
                earFlapDeg = abs(peekBob) * 14f
            }
            Mood.CURIOUS -> {
                val bob = sin(t * 3.6f)
                bobY = -abs(bob) * baseR * 0.12f
                tiltDeg = 11f + sin(t * 2.5f) * 3f
                earFlapDeg = 10f + sin(t * 5f) * 8f
            }
            Mood.THINKING -> {
                val slow = sin(t * 2.2f)
                bobY = -((slow + 1f) * 0.5f) * baseR * 0.07f
                tiltDeg = -9f + sin(t * 1.5f) * 2.2f
                earFlapDeg = -5f + sin(t * 2.2f) * 4f
            }
            Mood.TALKING -> {
                val beat = abs(sin(t * 7.2f))
                bobY = -beat * baseR * 0.15f
                squashX = 1f - 0.035f * beat
                squashY = 1f + 0.035f * beat
                tiltDeg = sin(t * 3.6f) * 5f
                earFlapDeg = sin(t * 7.2f) * 11f
            }
            Mood.HAPPY, Mood.STAR_EYES -> {
                val jump = abs(sin(t * 7.8f))
                bobY = -jump * baseR * 0.30f
                squashX = 1f - 0.06f * jump
                squashY = 1f + 0.06f * jump
                tiltDeg = sin(t * 3.9f) * 7f
                earFlapDeg = jump * 22f
            }
            Mood.WINK -> {
                val hop = abs(sin(t * 5f))
                bobY = -hop * baseR * 0.14f
                tiltDeg = 8.5f
                earFlapDeg = sin(t * 10f) * 14f
            }
            Mood.SLEEPY -> {
                val sleepBreath = sin(t * 1.3f)
                bobY = baseR * 0.07f - ((sleepBreath + 1f) * 0.5f) * baseR * 0.04f
                squashX = 1.05f + 0.03f * sleepBreath
                squashY = 0.95f - 0.03f * sleepBreath
                tiltDeg = 5f + sleepBreath * 1.5f
                earFlapDeg = -10f
            }
            Mood.WORRIED -> {
                val shiver = sin(t * 24f)
                bobY = -abs(sin(t * 4.5f)) * baseR * 0.07f
                squashX = 1.03f
                squashY = 0.97f
                tiltDeg = shiver * 3.5f
                earFlapDeg = -12f + shiver * 6f
            }
        }

        if (tapBounceProgress > 0.001f) {
            val jelly = sin(tapBounceProgress * PI.toFloat() * 2.6f) * tapBounceProgress
            squashX += jelly * 0.15f
            squashY -= jelly * 0.15f
            bobY -= sin(tapBounceProgress * PI.toFloat()) * baseR * 0.28f
        }

        val entranceOffset = (1f - peekRiseProgress) * baseR * 1.15f
        val headCy = groundY - baseR * 1.04f + bobY + entranceOffset
        val rx = baseR * 1.16f * squashX
        val ry = baseR * 0.98f * squashY

        // 1. BÓNG ĐỔ DƯỚI CHÂN BÒ
        val shadowScale = (1f - (-bobY / (baseR * 0.8f)).coerceIn(-0.15f, 0.45f)) * peekRiseProgress.coerceIn(0.2f, 1f)
        val shadowRx = baseR * 0.96f * shadowScale
        val shadowRy = baseR * 0.20f * shadowScale
        if (shadowRx > 1f && shadowRy > 1f) {
            shadowPaint.shader = RadialGradient(
                centerX, groundY, shadowRx,
                intArrayOf(Color.argb(55, 59, 35, 30), Color.argb(18, 59, 35, 30), Color.TRANSPARENT),
                floatArrayOf(0f, 0.65f, 1f),
                Shader.TileMode.CLAMP
            )
            rect.set(centerX - shadowRx, groundY - shadowRy, centerX + shadowRx, groundY + shadowRy)
            canvas.drawOval(rect, shadowPaint)
        }

        // 2. VẼ THÂN TRÊN & VÒNG CỔ CHUÔNG VÀNG (dưới đầu bò)
        drawTorsoAndBell(canvas, centerX, headCy, rx, ry, baseR, tiltDeg, t)

        // 3. VẼ ĐẦU BÒ SỮA CHIBI (Sừng + Tai vẫy + Đầu má phúng phính + Đốm bò + Vết thương + Mắt + Mõm hồng)
        canvas.save()
        canvas.rotate(tiltDeg, centerX, headCy)

        drawHorns(canvas, centerX, headCy, rx, ry)
        drawEars(canvas, centerX, headCy, rx, ry, earFlapDeg)
        drawChubbyCowHead(canvas, centerX, headCy, rx, ry)
        if (hurtLevel > 0) {
            drawHurtInjuries(canvas, centerX, headCy, rx, ry, baseR, t)
        }
        drawCowFace(canvas, centerX, headCy, rx, ry, baseR, now, t)

        canvas.restore()

        // 4. VẼ 2 MÓNG BÒ NHỎ LINH HOẠT (bám mép nhòm chữ, chống cằm, vẫy chào, ăn mừng, chắp móng van xin)
        drawCowHooves(canvas, centerX, headCy, rx, ry, baseR, t)

        // 5. VẼ BIỂU TƯỢNG CẢM XÚC BAY XUNG QUANH (?, •••, ♥, ✨, Zzz, 💦)
        drawFloatingEmotes(canvas, centerX, headCy, rx, ry, baseR, t)

        // Bắt buộc gọi postInvalidateOnAnimation() để hoạt ảnh 60fps chạy liên tục không bao giờ đứng hình!
        if (isShown) {
            postInvalidateOnAnimation()
        }
    }

    /** Vẽ phần thân trên nhỏ nhắn, vòng cổ xanh và chiếc chuông vàng lắc lư. */
    private fun drawTorsoAndBell(
        canvas: Canvas,
        cx: Float,
        headCy: Float,
        rx: Float,
        ry: Float,
        baseR: Float,
        tiltDeg: Float,
        t: Float
    ) {
        if (mood == Mood.LISTENING) return

        val bodyTop = headCy + ry * 0.58f
        val bodyBottom = headCy + ry * 1.12f
        val bodyHalfW = rx * 0.56f

        fillPaint.color = Color.parseColor("#FFF9F2")
        rect.set(cx - bodyHalfW, bodyTop, cx + bodyHalfW, bodyBottom)
        canvas.drawRoundRect(rect, bodyHalfW * 0.6f, bodyHalfW * 0.6f, fillPaint)
        canvas.drawRoundRect(rect, bodyHalfW * 0.6f, bodyHalfW * 0.6f, outlinePaint)

        // Dây vòng cổ xanh dương
        val collarY = headCy + ry * 0.84f
        path.reset()
        path.moveTo(cx - bodyHalfW * 0.82f, collarY - ry * 0.06f)
        path.quadTo(cx, collarY + ry * 0.14f, cx + bodyHalfW * 0.82f, collarY - ry * 0.06f)
        val oldStroke = outlinePaint.strokeWidth
        outlinePaint.color = collarColor
        outlinePaint.strokeWidth = baseR * 0.13f
        canvas.drawPath(path, outlinePaint)
        outlinePaint.color = outlineColor
        outlinePaint.strokeWidth = oldStroke

        // Chiếc chuông vàng nhỏ lắc lư dưới cổ
        val bellSwing = sin(t * 5.5f) * 10f + tiltDeg * 0.8f
        val bellCx = cx
        val bellCy = collarY + ry * 0.08f
        val bellR = baseR * 0.16f
        canvas.save()
        canvas.rotate(bellSwing, bellCx, bellCy - bellR * 0.5f)
        fillPaint.color = bellColor
        rect.set(bellCx - bellR, bellCy - bellR * 0.6f, bellCx + bellR, bellCy + bellR)
        canvas.drawRoundRect(rect, bellR * 0.7f, bellR * 0.7f, fillPaint)
        canvas.drawRoundRect(rect, bellR * 0.7f, bellR * 0.7f, outlinePaint)
        fillPaint.color = bellDarkColor
        canvas.drawCircle(bellCx, bellCy + bellR * 0.45f, bellR * 0.25f, fillPaint)
        canvas.restore()
    }

    /** Vẽ 2 chiếc sừng bò nhỏ cong màu vàng kem trên đỉnh đầu. */
    private fun drawHorns(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float) {
        for (dir in intArrayOf(-1, 1)) {
            val hx = cx + dir * rx * 0.48f
            val hy = cy - ry * 0.76f
            val hornW = rx * 0.22f
            val hornH = ry * 0.36f

            path.reset()
            path.moveTo(hx - dir * hornW * 0.45f, hy + hornH * 0.35f)
            path.quadTo(
                hx + dir * hornW * 0.65f,
                hy - hornH * 0.45f,
                hx + dir * hornW * 0.12f,
                hy - hornH * 0.85f
            )
            path.quadTo(
                hx - dir * hornW * 0.35f,
                hy - hornH * 0.45f,
                hx + dir * hornW * 0.35f,
                hy + hornH * 0.45f
            )
            path.close()

            fillPaint.color = hornColor
            canvas.drawPath(path, fillPaint)
            fillPaint.color = hornShadeColor
            canvas.drawCircle(hx, hy + hornH * 0.2f, hornW * 0.24f, fillPaint)
            canvas.drawPath(path, outlinePaint)
        }
    }

    /** Vẽ 2 tai bò cụp hai bên biết vẫy phập phồng theo cảm xúc. */
    private fun drawEars(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, flapDeg: Float) {
        for (dir in intArrayOf(-1, 1)) {
            val pivotX = cx + dir * rx * 0.78f
            val pivotY = cy - ry * 0.38f
            val earW = rx * 0.44f
            val earH = ry * 0.24f

            canvas.save()
            canvas.rotate(dir * (18f - flapDeg), pivotX, pivotY)

            rect.set(
                if (dir < 0) pivotX - earW else pivotX - earW * 0.1f,
                pivotY - earH * 0.5f,
                if (dir < 0) pivotX + earW * 0.1f else pivotX + earW,
                pivotY + earH * 0.5f
            )
            fillPaint.color = spotColor
            canvas.drawOval(rect, fillPaint)

            val insetW = earW * 0.22f
            val insetH = earH * 0.22f
            rect.inset(insetW, insetH)
            rect.offset(0f, earH * 0.08f)
            fillPaint.color = earInnerColor
            canvas.drawOval(rect, fillPaint)

            rect.set(
                if (dir < 0) pivotX - earW else pivotX - earW * 0.1f,
                pivotY - earH * 0.5f,
                if (dir < 0) pivotX + earW * 0.1f else pivotX + earW,
                pivotY + earH * 0.5f
            )
            canvas.drawOval(rect, outlinePaint)
            canvas.restore()
        }
    }

    /** Vẽ khuôn mặt bò sữa chibi má phúng phính (chubby cheeks) và đốm bò sữa nâu nguyên bản. */
    private fun drawChubbyCowHead(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float) {
        clipHeadPath.reset()
        val topY = cy - ry * 0.90f
        val bottomY = cy + ry * 0.86f
        clipHeadPath.moveTo(cx, topY)
        clipHeadPath.cubicTo(
            cx + rx * 0.72f, topY,
            cx + rx * 0.92f, cy - ry * 0.32f,
            cx + rx * 0.95f, cy - ry * 0.02f
        )
        clipHeadPath.cubicTo(
            cx + rx * 1.10f, cy + ry * 0.42f,
            cx + rx * 0.78f, bottomY,
            cx, bottomY
        )
        clipHeadPath.cubicTo(
            cx - rx * 0.78f, bottomY,
            cx - rx * 1.10f, cy + ry * 0.42f,
            cx - rx * 0.95f, cy - ry * 0.02f
        )
        clipHeadPath.cubicTo(
            cx - rx * 0.92f, cy - ry * 0.32f,
            cx - rx * 0.72f, topY,
            cx, topY
        )
        clipHeadPath.close()

        headGradPaint.shader = RadialGradient(
            cx - rx * 0.25f,
            cy - ry * 0.35f,
            maxOf(rx, ry) * 1.4f,
            intArrayOf(
                Color.parseColor("#FFFFFF"),
                Color.parseColor("#FFF8EE"),
                Color.parseColor("#F5E6D3")
            ),
            floatArrayOf(0f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(clipHeadPath, headGradPaint)

        canvas.save()
        canvas.clipPath(clipHeadPath)

        // Đốm lớn bên trán-thái dương phải (giống img_cow_think)
        fillPaint.color = spotColor
        canvas.drawCircle(cx + rx * 0.68f, cy - ry * 0.48f, rx * 0.50f, fillPaint)
        // Đốm nhỏ xinh trên đỉnh trán trái
        canvas.drawCircle(cx - rx * 0.24f, cy - ry * 0.85f, rx * 0.24f, fillPaint)
        // Đốm nhỏ bên thái dương trái
        fillPaint.color = darkSpotColor
        canvas.drawCircle(cx - rx * 0.76f, cy - ry * 0.32f, rx * 0.22f, fillPaint)

        canvas.restore()

        canvas.drawPath(clipHeadPath, outlinePaint)
    }

    /** Vẽ cục u sưng đỏ hồng trên đỉnh đầu & băng cá nhân khi bị đánh (hurtLevel >= 1). */
    private fun drawHurtInjuries(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        baseR: Float,
        t: Float
    ) {
        val pulse = 1f + sin(t * 15f) * 0.08f
        val bumpR = baseR * (0.18f + hurtLevel.coerceAtMost(5) * 0.035f) * pulse
        val bumpX = cx + rx * 0.08f
        val bumpY = cy - ry * 0.90f - bumpR * 0.55f

        fillPaint.color = Color.parseColor("#FDA4AF")
        canvas.drawCircle(bumpX, bumpY, bumpR, fillPaint)
        fillPaint.color = Color.parseColor("#FB7185")
        canvas.drawCircle(bumpX, bumpY - bumpR * 0.15f, bumpR * 0.60f, fillPaint)
        fillPaint.color = Color.argb(180, 255, 255, 255)
        canvas.drawCircle(bumpX - bumpR * 0.28f, bumpY - bumpR * 0.32f, bumpR * 0.22f, fillPaint)
        canvas.drawCircle(bumpX, bumpY, bumpR, outlinePaint)

        // Cấp 2+: băng cá nhân chữ X trên trán
        if (hurtLevel >= 2) {
            val bx = cx - rx * 0.35f
            val by = cy - ry * 0.48f
            val bw = baseR * 0.34f
            val bh = baseR * 0.14f
            drawSingleBandAid(canvas, bx, by, bw, bh, 32f)
            if (hurtLevel >= 3) {
                drawSingleBandAid(canvas, bx, by, bw, bh, -58f)
            }
        }
    }

    private fun drawSingleBandAid(canvas: Canvas, cx: Float, cy: Float, w: Float, h: Float, angleDeg: Float) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)
        rect.set(-w * 0.5f, -h * 0.5f, w * 0.5f, h * 0.5f)
        fillPaint.color = Color.parseColor("#FDBA74")
        canvas.drawRoundRect(rect, h * 0.5f, h * 0.5f, fillPaint)
        rect.set(-w * 0.20f, -h * 0.44f, w * 0.20f, h * 0.44f)
        fillPaint.color = Color.parseColor("#FED7AA")
        canvas.drawRoundRect(rect, h * 0.25f, h * 0.25f, fillPaint)
        rect.set(-w * 0.5f, -h * 0.5f, w * 0.5f, h * 0.5f)
        canvas.drawRoundRect(rect, h * 0.5f, h * 0.5f, featureStrokePaint)
        canvas.restore()
    }

    /** Vẽ mắt, má hồng 3 vạch anime, và chiếc mõm bò hồng phấn kèm biểu cảm miệng. */
    private fun drawCowFace(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        baseR: Float,
        now: Long,
        t: Float
    ) {
        val targetX: Float
        val targetY: Float
        when (mood) {
            Mood.LISTENING -> {
                targetX = typingGazeX * rx * 0.16f
                targetY = ry * 0.14f
            }
            Mood.THINKING -> {
                targetX = -rx * 0.10f
                targetY = -ry * 0.13f
            }
            Mood.CURIOUS -> {
                targetX = typingGazeX * rx * 0.14f
                targetY = -ry * 0.04f
            }
            Mood.TALKING -> {
                targetX = sin(t * 3.5f) * rx * 0.10f
                targetY = cos(t * 2.5f) * ry * 0.04f
            }
            else -> {
                if (now >= nextLookChangeMs) {
                    nextLookChangeMs = now + Random.nextLong(1700L, 3600L)
                    idleLookTargetX = (Random.nextFloat() - 0.5f) * 2f * rx * 0.11f
                    idleLookTargetY = (Random.nextFloat() - 0.5f) * 2f * ry * 0.07f
                }
                targetX = idleLookTargetX
                targetY = idleLookTargetY
            }
        }
        currentLookX += (targetX - currentLookX) * 0.16f
        currentLookY += (targetY - currentLookY) * 0.16f

        if (now >= nextBlinkAtMs && blinkStartMs == 0L) {
            blinkStartMs = now
        }
        var blinkOpen = 1f
        if (blinkStartMs > 0L) {
            val elapsed = now - blinkStartMs
            if (elapsed >= blinkDurationMs) {
                blinkStartMs = 0L
                nextBlinkAtMs = now + Random.nextLong(2100L, 4500L)
                blinkOpen = 1f
            } else {
                val p = elapsed.toFloat() / blinkDurationMs
                blinkOpen = abs(1f - 2f * p).coerceIn(0.08f, 1f)
            }
        }

        val eyeSpacing = rx * 0.36f
        val eyeY = cy - ry * 0.06f + currentLookY * 0.6f
        val leftEyeX = cx - eyeSpacing + currentLookX * 0.7f
        val rightEyeX = cx + eyeSpacing + currentLookX * 0.7f
        val eyeR = rx * 0.125f

        // 1. MÁ HỒNG PHÚNG PHÍNH + 3 GẠCH CHÉO ANIME (///)
        val blushY = cy + ry * 0.18f
        val blushRx = rx * 0.19f
        val blushRy = ry * 0.12f
        fillPaint.color = blushColor
        rect.set(cx - rx * 0.76f, blushY - blushRy, cx - rx * 0.76f + blushRx * 2, blushY + blushRy)
        canvas.drawOval(rect, fillPaint)
        rect.set(cx + rx * 0.76f - blushRx * 2, blushY - blushRy, cx + rx * 0.76f, blushY + blushRy)
        canvas.drawOval(rect, fillPaint)

        val oldStrokeW = featureStrokePaint.strokeWidth
        featureStrokePaint.color = blushLineColor
        featureStrokePaint.strokeWidth = oldStrokeW * 0.65f
        for (side in intArrayOf(-1, 1)) {
            val bcx = cx + side * rx * 0.57f
            for (i in -1..1) {
                val lx = bcx + i * (blushRx * 0.34f)
                canvas.drawLine(
                    lx - blushRx * 0.08f,
                    blushY + blushRy * 0.32f,
                    lx + blushRx * 0.12f,
                    blushY - blushRy * 0.32f,
                    featureStrokePaint
                )
            }
        }
        featureStrokePaint.color = outlineColor
        featureStrokePaint.strokeWidth = oldStrokeW

        // 2. ĐÔI MẮT BIỂU CẢM CỦA BÒ CON
        when (mood) {
            Mood.HURT -> {
                if (hurtLevel >= 2) {
                    fillPaint.color = Color.argb(175, 56, 189, 248)
                    val streamW = eyeR * 0.45f
                    val streamH = ry * (0.36f + sin(t * 14f) * 0.05f)
                    rect.set(leftEyeX - eyeR, eyeY + eyeR * 0.2f, leftEyeX - eyeR + streamW, eyeY + streamH)
                    canvas.drawRoundRect(rect, streamW, streamW, fillPaint)
                    rect.set(rightEyeX + eyeR - streamW, eyeY + eyeR * 0.2f, rightEyeX + eyeR, eyeY + streamH)
                    canvas.drawRoundRect(rect, streamW, streamW, fillPaint)
                }
                drawWorryChevronEye(canvas, leftEyeX, eyeY, eyeR * 1.15f, isLeft = true)
                drawWorryChevronEye(canvas, rightEyeX, eyeY, eyeR * 1.15f, isLeft = false)
                // Giọt nước mắt rưng rưng ở khóe mắt
                val tearR = eyeR * (0.42f + abs(sin(t * 10f)) * 0.12f)
                fillPaint.color = Color.parseColor("#38BDF8")
                canvas.drawCircle(leftEyeX - eyeR * 0.85f, eyeY + eyeR * 0.55f, tearR, fillPaint)
                canvas.drawCircle(rightEyeX + eyeR * 0.85f, eyeY + eyeR * 0.55f, tearR, fillPaint)
            }
            Mood.HAPPY -> {
                drawHappyArcEye(canvas, leftEyeX, eyeY, eyeR * 1.25f)
                drawHappyArcEye(canvas, rightEyeX, eyeY, eyeR * 1.25f)
            }
            Mood.WINK -> {
                drawGlossyCowEye(canvas, leftEyeX, eyeY, eyeR, blinkOpen)
                drawHappyArcEye(canvas, rightEyeX, eyeY, eyeR * 1.25f)
            }
            Mood.STAR_EYES -> {
                drawGlossyCowEye(canvas, leftEyeX, eyeY, eyeR * 1.12f, 1f, starCatchlight = true)
                drawGlossyCowEye(canvas, rightEyeX, eyeY, eyeR * 1.12f, 1f, starCatchlight = true)
            }
            Mood.SLEEPY -> {
                drawSleepyArcEye(canvas, leftEyeX, eyeY + eyeR * 0.15f, eyeR * 1.2f)
                drawSleepyArcEye(canvas, rightEyeX, eyeY + eyeR * 0.15f, eyeR * 1.2f)
            }
            Mood.WORRIED -> {
                // Khóc huhu hai hàng nước mắt chảy dài + giọt nước mắt rưng rưng khi xảy ra lỗi / mất mạng
                fillPaint.color = Color.argb(180, 56, 189, 248)
                val streamW = eyeR * 0.46f
                val streamH = ry * (0.38f + sin(t * 14f) * 0.05f)
                rect.set(leftEyeX - eyeR, eyeY + eyeR * 0.2f, leftEyeX - eyeR + streamW, eyeY + streamH)
                canvas.drawRoundRect(rect, streamW, streamW, fillPaint)
                rect.set(rightEyeX + eyeR - streamW, eyeY + eyeR * 0.2f, rightEyeX + eyeR, eyeY + streamH)
                canvas.drawRoundRect(rect, streamW, streamW, fillPaint)

                drawWorryChevronEye(canvas, leftEyeX, eyeY, eyeR * 1.15f, isLeft = true)
                drawWorryChevronEye(canvas, rightEyeX, eyeY, eyeR * 1.15f, isLeft = false)

                val tearR = eyeR * (0.42f + abs(sin(t * 10f)) * 0.12f)
                fillPaint.color = Color.parseColor("#38BDF8")
                canvas.drawCircle(leftEyeX - eyeR * 0.85f, eyeY + eyeR * 0.55f, tearR, fillPaint)
                canvas.drawCircle(rightEyeX + eyeR * 0.85f, eyeY + eyeR * 0.55f, tearR, fillPaint)
            }
            else -> {
                val scale = if (mood == Mood.CURIOUS || mood == Mood.LISTENING) 1.10f else 1f
                drawGlossyCowEye(canvas, leftEyeX, eyeY, eyeR * scale, blinkOpen)
                drawGlossyCowEye(canvas, rightEyeX, eyeY, eyeR * scale, blinkOpen)
            }
        }

        // 3. CHIẾC MÕM BÒ HỒNG PHẤN + 2 LỖ MŨI + MIỆNG BIỂU CẢM
        val snoutCx = cx + currentLookX * 0.45f
        val snoutCy = cy + ry * 0.30f + currentLookY * 0.35f
        val snoutRx = rx * 0.33f
        val snoutRy = ry * 0.22f

        rect.set(snoutCx - snoutRx, snoutCy - snoutRy, snoutCx + snoutRx, snoutCy + snoutRy)
        fillPaint.color = snoutColor
        canvas.drawOval(rect, fillPaint)
        featureStrokePaint.color = Color.parseColor("#E598A8")
        featureStrokePaint.strokeWidth = oldStrokeW * 0.55f
        canvas.drawOval(rect, featureStrokePaint)
        featureStrokePaint.color = outlineColor
        featureStrokePaint.strokeWidth = oldStrokeW

        // 2 lỗ mũi nhỏ hình hạt đậu
        fillPaint.color = nostrilColor
        val nostrilSpan = snoutRx * 0.48f
        val nostrilY = snoutCy - snoutRy * 0.25f
        val nostrilR = snoutRx * 0.11f
        canvas.drawCircle(snoutCx - nostrilSpan, nostrilY, nostrilR, fillPaint)
        canvas.drawCircle(snoutCx + nostrilSpan, nostrilY, nostrilR, fillPaint)

        // Miệng bò theo từng biểu cảm
        val mouthY = snoutCy + snoutRy * 0.18f
        when (mood) {
            Mood.HURT -> {
                val openRatio = 0.6f + 0.4f * abs(sin(t * 16f))
                val mw = snoutRx * 0.44f
                val mh = snoutRy * (0.42f + 0.18f * openRatio)
                rect.set(snoutCx - mw, mouthY - mh * 0.25f, snoutCx + mw, mouthY + mh * 0.85f)
                fillPaint.color = Color.parseColor("#9F1239")
                canvas.drawRoundRect(rect, mw * 0.5f, mw * 0.5f, fillPaint)
                canvas.drawRoundRect(rect, mw * 0.5f, mw * 0.5f, featureStrokePaint)
            }
            Mood.HAPPY, Mood.STAR_EYES, Mood.WAVE -> {
                val mw = snoutRx * 0.46f
                val mh = snoutRy * 0.58f
                path.reset()
                path.moveTo(snoutCx - mw, mouthY - mh * 0.1f)
                path.quadTo(snoutCx, mouthY + mh * 1.25f, snoutCx + mw, mouthY - mh * 0.1f)
                path.close()
                fillPaint.color = Color.parseColor("#7F1D1D")
                canvas.drawPath(path, fillPaint)

                rect.set(snoutCx - mw * 0.55f, mouthY + mh * 0.15f, snoutCx + mw * 0.55f, mouthY + mh * 0.82f)
                fillPaint.color = Color.parseColor("#FB7185")
                canvas.drawOval(rect, fillPaint)
                canvas.drawPath(path, featureStrokePaint)
            }
            Mood.TALKING -> {
                val openRatio = (sin(t * 14f) + 1f) * 0.5f
                val mw = snoutRx * 0.36f
                val mh = snoutRy * (0.22f + 0.38f * openRatio)
                rect.set(snoutCx - mw, mouthY - mh * 0.3f, snoutCx + mw, mouthY + mh)
                fillPaint.color = Color.parseColor("#991B1B")
                canvas.drawOval(rect, fillPaint)
                canvas.drawOval(rect, featureStrokePaint)
            }
            Mood.CURIOUS, Mood.LISTENING -> {
                val orad = snoutRx * 0.18f
                fillPaint.color = Color.parseColor("#881337")
                canvas.drawCircle(snoutCx, mouthY + orad * 0.3f, orad, fillPaint)
                canvas.drawCircle(snoutCx, mouthY + orad * 0.3f, orad, featureStrokePaint)
            }
            Mood.WORRIED -> {
                val mw = snoutRx * 0.40f
                val mh = snoutRy * 0.45f
                rect.set(snoutCx - mw, mouthY - mh * 0.2f, snoutCx + mw, mouthY + mh * 0.9f)
                fillPaint.color = Color.parseColor("#9F1239")
                canvas.drawRoundRect(rect, mw * 0.5f, mw * 0.5f, fillPaint)
                canvas.drawRoundRect(rect, mw * 0.5f, mw * 0.5f, featureStrokePaint)
            }
            Mood.SLEEPY -> {
                canvas.drawCircle(snoutCx, mouthY + snoutRy * 0.1f, snoutRx * 0.11f, featureStrokePaint)
            }
            else -> {
                val mw = snoutRx * 0.38f
                path.reset()
                path.moveTo(snoutCx - mw, mouthY)
                path.quadTo(snoutCx, mouthY + snoutRy * 0.52f, snoutCx + mw, mouthY)
                canvas.drawPath(path, featureStrokePaint)
            }
        }
    }

    private fun drawGlossyCowEye(
        canvas: Canvas,
        x: Float,
        y: Float,
        r: Float,
        blinkOpen: Float,
        starCatchlight: Boolean = false
    ) {
        val ry = (r * 1.12f * blinkOpen).coerceAtLeast(r * 0.16f)
        rect.set(x - r, y - ry, x + r, y + ry)
        fillPaint.color = Color.parseColor("#2A1612")
        canvas.drawOval(rect, fillPaint)

        if (blinkOpen > 0.35f) {
            if (starCatchlight) {
                drawStarShape(canvas, x - r * 0.22f, y - ry * 0.22f, r * 0.52f, Color.parseColor("#FACC15"))
                fillPaint.color = Color.WHITE
                canvas.drawCircle(x + r * 0.32f, y + ry * 0.28f, r * 0.18f, fillPaint)
            } else {
                fillPaint.color = Color.WHITE
                canvas.drawCircle(x - r * 0.28f, y - ry * 0.28f, r * 0.34f, fillPaint)
                canvas.drawCircle(x + r * 0.28f, y + ry * 0.26f, r * 0.16f, fillPaint)
            }
        }
    }

    private fun drawHappyArcEye(canvas: Canvas, x: Float, y: Float, r: Float) {
        path.reset()
        path.moveTo(x - r, y + r * 0.25f)
        path.quadTo(x, y - r * 0.95f, x + r, y + r * 0.25f)
        canvas.drawPath(path, featureStrokePaint)
    }

    private fun drawSleepyArcEye(canvas: Canvas, x: Float, y: Float, r: Float) {
        path.reset()
        path.moveTo(x - r, y - r * 0.15f)
        path.quadTo(x, y + r * 0.65f, x + r, y - r * 0.15f)
        canvas.drawPath(path, featureStrokePaint)
    }

    private fun drawWorryChevronEye(canvas: Canvas, x: Float, y: Float, r: Float, isLeft: Boolean) {
        path.reset()
        if (isLeft) {
            path.moveTo(x - r * 0.8f, y - r * 0.65f)
            path.lineTo(x + r * 0.65f, y)
            path.lineTo(x - r * 0.8f, y + r * 0.65f)
        } else {
            path.moveTo(x + r * 0.8f, y - r * 0.65f)
            path.lineTo(x - r * 0.65f, y)
            path.lineTo(x + r * 0.8f, y + r * 0.65f)
        }
        canvas.drawPath(path, featureStrokePaint)
    }

    /** Vẽ 2 bàn tay / móng bò nhỏ mũm mĩm. */
    private fun drawCowHooves(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        baseR: Float,
        t: Float
    ) {
        val pawR = baseR * 0.22f
        var leftX = cx - rx * 0.95f
        var leftY = cy + ry * 0.55f
        var rightX = cx + rx * 0.95f
        var rightY = cy + ry * 0.55f
        var leftAngle = 0f
        var rightAngle = 0f

        when (mood) {
            Mood.HURT -> {
                if (hurtLevel <= 1) {
                    leftX = cx - rx * 0.78f
                    rightX = cx + rx * 0.78f
                    leftY = cy + ry * 0.24f
                    rightY = cy + ry * 0.24f
                } else {
                    // Chắp 2 móng trước ngực vái lạy xin đừng đánh nữa
                    val prayBob = sin(t * 18f) * pawR * 0.45f
                    leftX = cx - pawR * 0.72f
                    rightX = cx + pawR * 0.72f
                    leftY = cy + ry * 0.72f + prayBob
                    rightY = cy + ry * 0.72f + prayBob
                    leftAngle = 18f
                    rightAngle = -18f
                }
            }
            Mood.LISTENING -> {
                val tapAlternating = sin(t * 10f) * pawR * 0.22f
                leftX = cx - rx * 0.55f
                rightX = cx + rx * 0.55f
                leftY = cy + ry * 0.82f + tapAlternating
                rightY = cy + ry * 0.82f - tapAlternating
            }
            Mood.THINKING -> {
                leftX = cx - rx * 0.68f
                leftY = cy + ry * 0.36f + sin(t * 2.5f) * pawR * 0.12f
                leftAngle = 22f
                rightX = cx + rx * 0.45f
                rightY = cy + ry * 0.84f
            }
            Mood.WAVE -> {
                leftX = cx - rx * 0.92f
                leftY = cy + ry * 0.55f
                val wave = sin(t * 11f)
                rightX = cx + rx * 1.05f + wave * pawR * 0.65f
                rightY = cy - ry * 0.28f - abs(wave) * pawR * 0.30f
                rightAngle = 25f + wave * 20f
            }
            Mood.TALKING -> {
                leftX = cx - rx * 1.02f
                leftY = cy + ry * 0.22f + sin(t * 7.2f) * pawR * 0.55f
                rightX = cx + rx * 1.02f
                rightY = cy + ry * 0.22f - sin(t * 7.2f) * pawR * 0.55f
            }
            Mood.HAPPY, Mood.STAR_EYES -> {
                val cheer = sin(t * 10f)
                leftX = cx - rx * 1.02f - cheer * pawR * 0.3f
                leftY = cy - ry * 0.35f - abs(cheer) * pawR * 0.35f
                rightX = cx + rx * 1.02f + cheer * pawR * 0.3f
                rightY = cy - ry * 0.35f - abs(cheer) * pawR * 0.35f
                leftAngle = -28f
                rightAngle = 28f
            }
            Mood.WINK -> {
                leftX = cx - rx * 0.88f
                leftY = cy + ry * 0.55f
                rightX = cx + rx * 1.04f
                rightY = cy - ry * 0.18f + sin(t * 7f) * pawR * 0.25f
                rightAngle = 24f
            }
            Mood.WORRIED -> {
                leftX = cx - rx * 0.78f
                rightX = cx + rx * 0.78f
                leftY = cy + ry * 0.28f
                rightY = cy + ry * 0.28f
            }
            else -> {
                leftY += sin(t * 2.4f) * pawR * 0.25f
                rightY += sin(t * 2.4f + 1.2f) * pawR * 0.25f
            }
        }

        drawSingleHoof(canvas, leftX, leftY, pawR, leftAngle)
        drawSingleHoof(canvas, rightX, rightY, pawR, rightAngle)
    }

    private fun drawSingleHoof(canvas: Canvas, x: Float, y: Float, r: Float, angleDeg: Float) {
        canvas.save()
        canvas.rotate(angleDeg, x, y)
        rect.set(x - r, y - r * 0.9f, x + r, y + r * 0.9f)
        fillPaint.color = Color.parseColor("#FFFDF9")
        canvas.drawOval(rect, fillPaint)

        rect.set(x - r * 0.82f, y + r * 0.05f, x + r * 0.82f, y + r * 0.88f)
        fillPaint.color = hoofColor
        canvas.drawOval(rect, fillPaint)

        rect.set(x - r, y - r * 0.9f, x + r, y + r * 0.9f)
        canvas.drawOval(rect, outlinePaint)
        canvas.restore()
    }

    /** Vẽ các hiệu ứng hoạt họa xung quanh chú bò (?, •••, ♥, ✨, Zzz, 💦, vạch cảm xúc). */
    private fun drawFloatingEmotes(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        baseR: Float,
        t: Float
    ) {
        when (mood) {
            Mood.HURT -> {
                fillPaint.color = Color.parseColor("#0EA5E9")
                val dropOffset = ((t * 3.2f) % 1f) * baseR * 0.22f
                canvas.drawCircle(cx - rx * 1.05f - dropOffset, cy - ry * 0.52f + dropOffset, baseR * 0.09f, fillPaint)
                canvas.drawCircle(cx + rx * 1.05f + dropOffset, cy - ry * 0.52f + dropOffset, baseR * 0.09f, fillPaint)
            }
            Mood.LISTENING -> {
                val pulse = (sin(t * 10f) + 1f) * 0.5f
                val oldW = featureStrokePaint.strokeWidth
                featureStrokePaint.color = Color.parseColor("#F59E0B")
                featureStrokePaint.strokeWidth = oldW * 1.25f
                val lx = cx - rx * 1.16f - pulse * baseR * 0.08f
                val rxPos = cx + rx * 1.16f + pulse * baseR * 0.08f
                canvas.drawLine(lx, cy - ry * 0.15f, lx - baseR * 0.18f, cy - ry * 0.25f, featureStrokePaint)
                canvas.drawLine(rxPos, cy - ry * 0.15f, rxPos + baseR * 0.18f, cy - ry * 0.25f, featureStrokePaint)
                featureStrokePaint.color = outlineColor
                featureStrokePaint.strokeWidth = oldW
            }
            Mood.THINKING -> {
                val qx = cx - rx * 1.05f
                val qy = cy - ry * 0.62f + sin(t * 3.5f) * baseR * 0.12f
                textPropPaint.color = Color.parseColor("#0EA5E9")
                textPropPaint.textSize = baseR * 0.72f
                canvas.drawText("?", qx, qy, textPropPaint)

                val bx = cx + rx * 1.05f
                val by = cy - ry * 0.75f + cos(t * 3.5f) * baseR * 0.09f
                val bw = baseR * 0.68f
                val bh = baseR * 0.44f
                fillPaint.color = Color.WHITE
                rect.set(bx - bw * 0.5f, by - bh * 0.5f, bx + bw * 0.5f, by + bh * 0.5f)
                canvas.drawRoundRect(rect, bh * 0.5f, bh * 0.5f, fillPaint)
                canvas.drawRoundRect(rect, bh * 0.5f, bh * 0.5f, outlinePaint)

                fillPaint.color = Color.parseColor("#0D9488")
                for (i in -1..1) {
                    val dotX = bx + i * (bw * 0.22f)
                    val dotY = by + sin(t * 6.5f - i * 0.9f) * (bh * 0.15f)
                    canvas.drawCircle(dotX, dotY, baseR * 0.055f, fillPaint)
                }
            }
            Mood.CURIOUS -> {
                val qx = cx - rx * 1.02f
                val qy = cy - ry * 0.58f + sin(t * 4.5f) * baseR * 0.12f
                textPropPaint.color = Color.parseColor("#0EA5E9")
                textPropPaint.textSize = baseR * 0.68f
                canvas.drawText("?", qx, qy, textPropPaint)
            }
            Mood.WINK -> {
                val floatUp = (t * 0.9f) % 1f
                val hx = cx + rx * 0.98f + sin(floatUp * 5f) * baseR * 0.1f
                val hy = cy - ry * (0.45f + floatUp * 0.55f)
                textPropPaint.color = Color.parseColor("#F43F5E")
                textPropPaint.textSize = baseR * 0.55f
                canvas.drawText("♥", hx, hy, textPropPaint)
            }
            Mood.HAPPY, Mood.STAR_EYES -> {
                val pulse = (sin(t * 8f) + 1f) * 0.5f
                drawStarShape(
                    canvas,
                    cx - rx * 1.08f,
                    cy - ry * 0.72f,
                    baseR * (0.18f + 0.07f * pulse),
                    Color.parseColor("#F59E0B")
                )
                drawStarShape(
                    canvas,
                    cx + rx * 1.08f,
                    cy - ry * 0.68f,
                    baseR * (0.20f - 0.06f * pulse),
                    Color.parseColor("#14B8A6")
                )
            }
            Mood.TALKING -> {
                val wave = (sin(t * 8.5f) + 1f) * 0.5f
                drawStarShape(
                    canvas,
                    cx + rx * 1.08f,
                    cy - ry * 0.66f,
                    baseR * (0.16f + 0.05f * wave),
                    Color.parseColor("#14B8A6")
                )
            }
            Mood.SLEEPY -> {
                val bubbleR = baseR * (0.16f + 0.08f * ((sin(t * 1.3f) + 1f) * 0.5f))
                fillPaint.color = Color.argb(130, 186, 230, 253)
                canvas.drawCircle(cx + rx * 0.25f, cy + ry * 0.20f, bubbleR, fillPaint)

                textPropPaint.color = Color.parseColor("#0D9488")
                for (i in 0..1) {
                    val phase = ((t * 0.5f + i * 0.5f) % 1f)
                    val zx = cx + rx * (0.72f + phase * 0.42f)
                    val zy = cy - ry * (0.50f + phase * 0.70f)
                    textPropPaint.alpha = ((1f - abs(phase - 0.5f) * 2f).coerceIn(0f, 1f) * 220).toInt()
                    textPropPaint.textSize = baseR * (0.34f + phase * 0.22f)
                    canvas.drawText("Z", zx, zy, textPropPaint)
                }
                textPropPaint.alpha = 255
            }
            Mood.WORRIED -> {
                fillPaint.color = Color.parseColor("#0EA5E9")
                val dropOffset = ((t * 2.2f) % 1f) * baseR * 0.16f
                canvas.drawCircle(cx - rx * 1.05f - dropOffset, cy - ry * 0.62f + dropOffset, baseR * 0.09f, fillPaint)
                canvas.drawCircle(cx - rx * 0.88f - dropOffset, cy - ry * 0.82f + dropOffset, baseR * 0.07f, fillPaint)
            }
            else -> Unit
        }
    }

    private fun drawStarShape(canvas: Canvas, x: Float, y: Float, r: Float, color: Int) {
        fillPaint.color = color
        path.reset()
        path.moveTo(x, y - r)
        path.quadTo(x, y, x + r, y)
        path.quadTo(x, y, x, y + r)
        path.quadTo(x, y, x - r, y)
        path.quadTo(x, y, x, y - r)
        path.close()
        canvas.drawPath(path, fillPaint)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) postInvalidateOnAnimation()
    }
}
