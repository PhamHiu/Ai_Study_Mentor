package com.aistudymentor.ui.chat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import androidx.core.view.isVisible
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lớp phủ pháo hoa vẽ bằng Canvas cho màn Kết quả luyện tập (`#m-result`; Chủ: B).
 *
 * - [Mode.CELEBRATE]: pháo bay lên rồi nổ thành vòng hạt có đuôi sáng, lấp lánh, rơi theo trọng lực.
 * - [Mode.ENCOURAGE]: vài đốm sáng dịu bay lên chậm — động viên nhẹ nhàng khi điểm chưa cao.
 *
 * Màu lấy từ bảng màu của app (teal / sun / coral / sky / violet). Không nhận chạm (không chặn nút bên dưới).
 * Tôn trọng cài đặt "Tắt hiệu ứng chuyển động" của Android: khi tắt thì không chạy.
 */
class FireworksView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Mode { CELEBRATE, ENCOURAGE }

    private class Rocket(
        var x: Float, var y: Float,
        var vx: Float, var vy: Float,
        val color: Int, val targetY: Float
    ) {
        val trail = ArrayDeque<Pair<Float, Float>>()
    }

    private class Spark(
        var x: Float, var y: Float,
        var vx: Float, var vy: Float,
        val color: Int,
        var life: Float, val maxLife: Float,
        val size: Float,
        val twinkle: Boolean,
        val gravityScale: Float
    ) {
        var px = x
        var py = y
    }

    private val density = resources.displayMetrics.density
    private val rockets = mutableListOf<Rocket>()
    private val sparks = mutableListOf<Spark>()

    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }

    private var mode = Mode.CELEBRATE
    private var running = false
    private var startNanos = 0L
    private var lastNanos = 0L
    private var nextLaunchAt = 0f
    private var durationSec = 3.2f
    private var openingBurstDone = false

    init {
        // Lớp phần cứng riêng để chế độ hòa màu ADD (phát sáng) chạy đúng và mượt
        setLayerType(LAYER_TYPE_HARDWARE, null)
        isClickable = false
        isFocusable = false
    }

    /** Bắt đầu hiệu ứng. [durationMs]: thời gian còn phóng pháo; hạt đang bay sẽ tắt dần sau đó. */
    fun play(mode: Mode, durationMs: Long = 3_200L) {
        if (animationsDisabled()) {
            isVisible = false
            return
        }
        this.mode = mode
        durationSec = durationMs / 1000f
        rockets.clear()
        sparks.clear()
        isVisible = true
        running = true
        startNanos = System.nanoTime()
        lastNanos = startNanos
        nextLaunchAt = 0f
        openingBurstDone = false
        removeCallbacks(frame)
        postOnAnimation(frame)
    }

    fun stop() {
        running = false
        rockets.clear()
        sparks.clear()
        removeCallbacks(frame)
        isVisible = false
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    private val frame = object : Runnable {
        override fun run() {
            if (!running) return
            val now = System.nanoTime()
            val dt = ((now - lastNanos) / 1e9f).coerceIn(0f, 0.05f)   // chặn bước lớn khi máy giật khung
            lastNanos = now
            val t = (now - startNanos) / 1e9f

            if (width > 0 && height > 0) {
                if (t < durationSec) spawn(t)
                step(dt)
            }
            invalidate()

            if (t >= durationSec && rockets.isEmpty() && sparks.isEmpty()) {
                stop()
            } else {
                postOnAnimation(this)
            }
        }
    }

    // ── Sinh pháo / đốm sáng ─────────────────────────────────────────────

    private fun spawn(t: Float) {
        if (t < nextLaunchAt) return
        val w = width.toFloat()
        val h = height.toFloat()
        when (mode) {
            Mode.CELEBRATE -> {
                if (!openingBurstDone) {
                    // Phát nổ ngay 1 quả lớn ở giữa để có phản hồi tức thì
                    explode(w * 0.5f, h * 0.24f, PALETTE.random(), big = true)
                    openingBurstDone = true
                }
                launchRocket(w, h)
                nextLaunchAt = t + Random.nextDouble(0.28, 0.55).toFloat()
            }
            Mode.ENCOURAGE -> {
                repeat(3) {
                    val x = Random.nextFloat() * w
                    sparks += Spark(
                        x = x, y = h + 10f,
                        vx = (Random.nextFloat() - 0.5f) * 20f * density,
                        vy = -(40f + Random.nextFloat() * 60f) * density,
                        color = SOFT_PALETTE.random(),
                        life = 0f, maxLife = 2.4f + Random.nextFloat(),
                        size = (1.4f + Random.nextFloat() * 1.6f) * density,
                        twinkle = true, gravityScale = 0f
                    )
                }
                nextLaunchAt = t + 0.12f
            }
        }
    }

    private fun launchRocket(w: Float, h: Float) {
        val targetY = h * (0.14f + Random.nextFloat() * 0.30f)
        val startX = w * (0.18f + Random.nextFloat() * 0.64f)
        val distance = h - targetY
        val vy = -kotlin.math.sqrt(2f * GRAVITY * density * distance) * 1.05f
        rockets += Rocket(
            x = startX, y = h + 8f,
            vx = (Random.nextFloat() - 0.5f) * 60f * density,
            vy = vy,
            color = PALETTE.random(),
            targetY = targetY
        )
    }

    private fun explode(x: Float, y: Float, color: Int, big: Boolean = false) {
        val count = if (big) 96 else 64 + Random.nextInt(24)
        val speed = (if (big) 230f else 170f + Random.nextFloat() * 70f) * density
        val second = PALETTE.random()
        for (i in 0 until count) {
            val angle = (2 * PI * i / count).toFloat() + Random.nextFloat() * 0.08f
            // 2 vòng: vòng ngoài nhanh, vòng trong chậm + đổi màu ⇒ quả pháo có chiều sâu
            val ring = if (i % 3 == 0) 0.55f else 1f
            val s = speed * ring * (0.85f + Random.nextFloat() * 0.3f)
            sparks += Spark(
                x = x, y = y,
                vx = cos(angle) * s, vy = sin(angle) * s,
                color = if (ring < 1f) second else color,
                life = 0f, maxLife = 1.1f + Random.nextFloat() * 0.7f,
                size = (1.6f + Random.nextFloat() * 1.2f) * density,
                twinkle = Random.nextFloat() < 0.35f,
                gravityScale = 1f
            )
        }
        // Chớp sáng trung tâm
        sparks += Spark(x, y, 0f, 0f, Color.WHITE, 0f, 0.22f, 14f * density, twinkle = false, gravityScale = 0f)
    }

    // ── Vật lý ───────────────────────────────────────────────────────────

    private fun step(dt: Float) {
        val drag = DRAG.pow(dt * 60f)
        val g = GRAVITY * density

        val rIt = rockets.iterator()
        while (rIt.hasNext()) {
            val r = rIt.next()
            r.trail.addLast(r.x to r.y)
            if (r.trail.size > 10) r.trail.removeFirst()
            r.vy += g * dt
            r.x += r.vx * dt
            r.y += r.vy * dt
            if (r.y <= r.targetY || r.vy >= -40f * density) {
                explode(r.x, r.y, r.color)
                rIt.remove()
            }
        }

        val sIt = sparks.iterator()
        while (sIt.hasNext()) {
            val s = sIt.next()
            s.life += dt
            if (s.life >= s.maxLife) {
                sIt.remove()
                continue
            }
            s.px = s.x
            s.py = s.y
            s.vx *= drag
            s.vy = s.vy * drag + g * s.gravityScale * dt
            s.x += s.vx * dt
            s.y += s.vy * dt
        }
    }

    // ── Vẽ ───────────────────────────────────────────────────────────────

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        for (r in rockets) {
            var i = 0
            var prev: Pair<Float, Float>? = null
            for (p in r.trail) {
                prev?.let { (px, py) ->
                    val a = (i.toFloat() / r.trail.size)
                    corePaint.color = withAlpha(r.color, (a * 200).toInt())
                    corePaint.strokeWidth = 2.2f * density * a
                    canvas.drawLine(px, py, p.first, p.second, corePaint)
                }
                prev = p
                i++
            }
            glowPaint.color = withAlpha(r.color, 90)
            canvas.drawCircle(r.x, r.y, 5f * density, glowPaint)
            glowPaint.color = withAlpha(Color.WHITE, 230)
            canvas.drawCircle(r.x, r.y, 1.8f * density, glowPaint)
        }

        for (s in sparks) {
            val progress = s.life / s.maxLife
            var alpha = (1f - progress).pow(1.4f)
            if (s.twinkle) alpha *= 0.55f + 0.45f * sin(s.life * 38f + s.x).coerceAtLeast(0f)
            val a = (alpha * 255).toInt().coerceIn(0, 255)
            if (a <= 2) continue

            // Quầng sáng mờ phía sau
            glowPaint.color = withAlpha(s.color, (a * 0.22f).toInt())
            canvas.drawCircle(s.x, s.y, s.size * 3.2f, glowPaint)
            // Đuôi sáng
            corePaint.color = withAlpha(s.color, a)
            corePaint.strokeWidth = s.size
            canvas.drawLine(s.px, s.py, s.x, s.y, corePaint)
            // Lõi trắng nhỏ cho cảm giác "nóng"
            glowPaint.color = withAlpha(Color.WHITE, (a * 0.7f).toInt())
            canvas.drawCircle(s.x, s.y, s.size * 0.45f, glowPaint)
        }
    }

    private fun animationsDisabled(): Boolean =
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private companion object {
        const val GRAVITY = 260f        // dp/s² — rơi chậm, mềm
        const val DRAG = 0.972f         // lực cản mỗi khung 60fps

        val PALETTE = intArrayOf(
            Color.parseColor("#2DD4BF"),   // teal (màu chính của app)
            Color.parseColor("#5EEAD4"),   // teal sáng
            Color.parseColor("#FCD34D"),   // sun
            Color.parseColor("#FB7185"),   // coral
            Color.parseColor("#60A5FA"),   // sky
            Color.parseColor("#A78BFA")    // violet
        )
        val SOFT_PALETTE = intArrayOf(
            Color.parseColor("#5EEAD4"),
            Color.parseColor("#93C5FD"),
            Color.parseColor("#FDE68A")
        )

        fun IntArray.random(): Int = this[Random.nextInt(size)]
    }
}
