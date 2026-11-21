package com.aistudymentor.ui.auth

import android.animation.TimeAnimator
import android.os.Bundle
import android.view.View
import android.view.animation.PathInterpolator
import androidx.fragment.app.Fragment
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentWelcomeBinding
import kotlin.math.abs

/**
 * Màn khởi động — splash động (prototype v4.3 m-welcome). Mở mỗi lần vào app.
 * Chỉ chạy hiệu ứng theo [SplashTimeline]; chuyển màn do MainActivity làm (hết [SplashTimeline.LEAVE_MS] VÀ đã biết màn đích
 * — `MainViewModel.splashDone` + `destination`). Không có nghiệp vụ nên không cần ViewModel.
 */
class WelcomeFragment : Fragment(R.layout.fragment_welcome) {

    private var _binding: FragmentWelcomeBinding? = null
    private val binding get() = _binding!!
    private var animator: TimeAnimator? = null
    private var wheelAngle = 0f
    private var shownPhase: SplashTimeline.Phase? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentWelcomeBinding.bind(view)
        binding.authBg.show(AuthBackgroundLayouts.WELCOME)
        animator = TimeAnimator().apply {
            setTimeListener { anim, total, delta ->
                render(total, delta)
                if (total >= SplashTimeline.DOOR_CLOSED_MS) anim.end()   // cửa đã đóng ⇒ dừng, không chạy khung hình thừa
            }
            start()
        }
    }

    /** Vẽ 1 khung hình tại thời điểm [elapsed] ms kể từ lúc mở splash. */
    private fun render(elapsed: Long, delta: Long) = with(binding) {
        val phase = SplashTimeline.phase(elapsed)
        val speed = SplashTimeline.speed(elapsed)
        val fast = phase == SplashTimeline.Phase.FAST
        val density = resources.displayMetrics.density

        // Thanh tải + vị trí bò (prototype @keyframes auLoad / auCowGo)
        val p = progressAt(elapsed)
        val trackWidth = loadTrack.width
        loadFill.layoutParams = loadFill.layoutParams.apply { width = (trackWidth * p).toInt() }
        loadFill.requestLayout()
        cow.translationX = trackWidth * p - cow.width / 2f

        // Đoạn cuối thanh tải (≈80% → 100%): bò nhỏ dần TỪ TỪ theo thời gian (chân vẫn chạm đất) như đang đi xa
        // về phía cửa. Tính theo thời gian chứ không theo % vì đoạn 80 → 95% thanh tải chạy rất nhanh.
        cow.pivotX = cow.width / 2f
        cow.pivotY = cow.height.toFloat()
        val shrink = ((elapsed - SHRINK_START_MS) / (SplashTimeline.DOOR_MS - SHRINK_START_MS)).coerceIn(0f, 1f)
        var scale = 1f - (1f - NEAR_DOOR_SCALE) * SHRINK_EASE.getInterpolation(shrink)
        cow.alpha = 1f

        // Bò chạy vào cửa lớp (prototype auCowIn: +26dp, nhỏ thêm một chút, mờ dần)
        if (phase == SplashTimeline.Phase.DOOR) {
            val t = ((elapsed - SplashTimeline.DOOR_MS) / DOOR_ENTER_MS).coerceIn(0f, 1f)
            val k = DOOR_EASE.getInterpolation(t)
            cow.translationX += 26 * density * k
            scale *= 1f - (1f - ENTER_SCALE) * SHRINK_EASE.getInterpolation(t)
            cow.alpha = 1f - k
        }
        cow.scaleX = scale
        cow.scaleY = scale

        // Cánh cửa: mở trước khi bò tới, đóng chậm lại sau khi bò đã vào hẳn
        doorLeaf.pivotX = 0f
        doorLeaf.pivotY = doorLeaf.height / 2f
        doorLeaf.cameraDistance = 6000 * density
        doorLeaf.rotationY = DOOR_OPEN_ANGLE * doorOpenness(elapsed)

        // Nhún người + nghiêng về trước theo nấc tốc độ; bánh xe chân quay nhanh dần
        val bobPeriod = when { fast -> listOf(240f, 180f, 130f)[speed - 1]; phase == SplashTimeline.Phase.RUN -> 320f; else -> 550f }
        cowBody.translationY = -4 * density * triangle(elapsed / bobPeriod)
        cowBody.pivotX = cowBody.width / 2f
        cowBody.pivotY = cowBody.height.toFloat()
        cowBody.rotation = if (fast) listOf(4f, 7f, 10f)[speed - 1] else 0f
        val spinPeriod = when { fast -> listOf(270f, 190f, 120f)[speed - 1]; phase == SplashTimeline.Phase.RUN -> 420f; else -> 600f }
        wheelAngle = (wheelAngle + 360f * delta / spinPeriod) % 360f
        cowWheel.rotation = wheelAngle

        // Vệt tốc độ + khói dưới chân chỉ hiện khi tăng tốc, dày dần theo nấc
        speedLines.alpha = if (fast) listOf(0.35f, 0.7f, 1f)[speed - 1] else 0f
        smoke.alpha = if (fast) listOf(0.45f, 0.75f, 1f)[speed - 1] else 0f
        listOf(line1, line2, line3).forEachIndexed { i, line ->
            val t = ((elapsed + i * 120) % 350) / 350f
            line.translationX = (6 - 16 * t) * density
            line.alpha = if (t < 0.3f) t / 0.3f else 1f - (t - 0.3f) / 0.7f
        }
        listOf(puff1, puff2, puff3).forEachIndexed { i, puff ->
            val t = ((elapsed + i * 140) % 420) / 420f
            puff.translationX = -16 * density * t
            puff.translationY = -6 * density * t
            puff.scaleX = 0.4f + 1.1f * t
            puff.scaleY = puff.scaleX
            puff.alpha = 0.95f * (1 - t)
        }

        // Dòng trạng thái đổi theo pha
        if (phase != shownPhase) {
            shownPhase = phase
            tvStatus.setText(
                when (phase) {
                    SplashTimeline.Phase.RUN -> R.string.splash_status_run
                    SplashTimeline.Phase.FAST -> R.string.splash_status_fast
                    SplashTimeline.Phase.WALK -> R.string.splash_status_walk
                    SplashTimeline.Phase.DOOR -> R.string.splash_status_door
                }
            )
        }
    }

    override fun onDestroyView() {
        animator?.cancel()
        animator = null
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val DOOR_ENTER_MS = 600f
        val DOOR_EASE = PathInterpolator(0.5f, 0f, 0.8f, 0.6f)
        /** Bò còn chừng này khi tới 100% thanh tải. */
        const val NEAR_DOOR_SCALE = 0.85f
        /** Bắt đầu nhỏ dần (≈ lúc thanh tải tới 80%) — kéo dài tới [SplashTimeline.DOOR_MS] (~1,3 s). */
        const val SHRINK_START_MS = 2000f
        /** Lúc vào cửa: nhỏ thêm còn chừng này (so với kích thước khi tới cửa). */
        const val ENTER_SCALE = 0.7f
        val SHRINK_EASE = PathInterpolator(0.42f, 0f, 0.58f, 1f)
        /** Góc cánh cửa khi mở hẳn (quay quanh bản lề trái). */
        const val DOOR_OPEN_ANGLE = -75f
        val DOOR_OPEN_EASE = PathInterpolator(0.3f, 0f, 0.2f, 1f)
        val DOOR_CLOSE_EASE = PathInterpolator(0.45f, 0f, 0.55f, 1f)

        /** Độ mở cửa 0 (đóng) .. 1 (mở hẳn) tại [elapsed] ms. */
        fun doorOpenness(elapsed: Long): Float = when {
            elapsed < SplashTimeline.DOOR_OPEN_MS -> 0f
            elapsed < SplashTimeline.DOOR_MS -> DOOR_OPEN_EASE.getInterpolation(
                (elapsed - SplashTimeline.DOOR_OPEN_MS).toFloat() / (SplashTimeline.DOOR_MS - SplashTimeline.DOOR_OPEN_MS))
            elapsed < SplashTimeline.DOOR_END_MS -> 1f
            else -> 1f - DOOR_CLOSE_EASE.getInterpolation(
                ((elapsed - SplashTimeline.DOOR_END_MS).toFloat() / (SplashTimeline.DOOR_CLOSED_MS - SplashTimeline.DOOR_END_MS)).coerceAtMost(1f))
        }
        // 3 đoạn của @keyframes auLoad: 0→20% · 20→95% · 95→100%
        val SEG_1 = PathInterpolator(0.35f, 0.15f, 0.55f, 1f)
        val SEG_2 = PathInterpolator(0.6f, 0.02f, 0.9f, 0.55f)
        val SEG_3 = PathInterpolator(0.15f, 0.7f, 0.4f, 1f)

        /** Tỉ lệ thanh tải (0..1) tại [elapsed] ms. */
        fun progressAt(elapsed: Long): Float {
            val t = elapsed.toFloat()
            return when {
                t < SplashTimeline.FAST_MS -> 0.20f * SEG_1.getInterpolation(t / SplashTimeline.FAST_MS)
                t < SplashTimeline.WALK_MS -> 0.20f + 0.75f * SEG_2.getInterpolation((t - SplashTimeline.FAST_MS) / (SplashTimeline.WALK_MS - SplashTimeline.FAST_MS))
                t < SplashTimeline.DOOR_MS -> 0.95f + 0.05f * SEG_3.getInterpolation((t - SplashTimeline.WALK_MS) / (SplashTimeline.DOOR_MS - SplashTimeline.WALK_MS))
                else -> 1f
            }
        }

        /** Sóng tam giác 0→1→0 (thay `animation-direction: alternate`). */
        fun triangle(x: Float): Float = 1f - abs((x % 2f) - 1f)
    }
}
