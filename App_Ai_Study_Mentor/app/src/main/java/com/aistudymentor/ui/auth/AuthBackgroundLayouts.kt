package com.aistudymentor.ui.auth

import kotlin.random.Random

/**
 * Vị trí 4 vòng tròn nền của các màn auth — NGẪU NHIÊN mỗi lần hiện màn (trước đây cố định theo prototype `AU_BG`).
 * Hàm thuần, test được trên JVM. Mỗi vòng: tâm x, y theo % kích thước màn và đường kính tính bằng dp.
 *
 * Quy tắc để luôn hài hòa: mỗi góc màn (trên-trái, trên-phải, dưới-trái, dưới-phải) đúng 1 vòng, tâm sát mép trái / phải
 * (chỉ lộ một phần), đường kính [MIN_DIAMETER]–[MAX_DIAMETER] dp.
 * Màn Khởi động: vòng lớn cố định sau logo ([WELCOME_CENTER]) + 4 bóng ngẫu nhiên, KHÔNG chạm vùng logo ở giữa —
 * vùng là hình ELIP DỌC (bán trục [LOGO_ZONE_RX_DP] × [LOGO_ZONE_RY_DP]), bóng cách mép elip ≥ [LOGO_GAP_DP]
 * (cần kích thước màn để đo khoảng cách thật).
 */
object AuthBackgroundLayouts {

    data class Circle(val xPercent: Float, val yPercent: Float, val diameterDp: Float)

    const val WELCOME = "welcome"
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val FORGOT = "forgot"
    const val OTP = "otp"
    const val NEW_PASSWORD = "newpw"
    const val SETUP_0 = "setup-0"
    const val SETUP_1 = "setup-1"
    const val SETUP_2 = "setup-2"

    const val MIN_DIAMETER = 140f
    const val MAX_DIAMETER = 240f

    /** Vòng lớn giữa màn Khởi động (sau logo + chữ) — không đổi chỗ. */
    val WELCOME_CENTER = Circle(50f, 44f, 300f)

    /** Vùng logo ở giữa màn Khởi động: elip dọc tâm (50%, 44%) bao logo + tên app + khẩu hiệu. */
    const val LOGO_ZONE_X = 50f
    const val LOGO_ZONE_Y = 44f
    const val LOGO_ZONE_RX_DP = 125f
    const val LOGO_ZONE_RY_DP = 215f

    /** Khoảng cách tối thiểu (dp) giữa mép bóng và mép elip vùng logo. */
    const val LOGO_GAP_DP = 16f

    private enum class Corner(val left: Boolean, val top: Boolean) { TOP_LEFT(true, true), TOP_RIGHT(false, true), BOTTOM_LEFT(true, false), BOTTOM_RIGHT(false, false) }

    /**
     * Bố cục ngẫu nhiên cho màn [key]: 4 bóng (màn Khởi động: vòng logo + 4 bóng). [widthDp] × [heightDp] = kích thước màn,
     * dùng để giữ bóng màn Khởi động không chạm elip vùng logo.
     */
    fun randomLayout(key: String?, widthDp: Float = 400f, heightDp: Float = 860f, random: Random = Random.Default): List<Circle> {
        val corners = Corner.entries.shuffled(random)
        if (key != WELCOME) return corners.map { randomCircle(it, random) }
        // Thử vài lần cho mỗi bóng; vẫn chạm logo ⇒ đẩy ra sát góc với cỡ nhỏ nhất (luôn xa logo)
        val balls = corners.map { corner ->
            generateSequence { randomCircle(corner, random) }.take(MAX_TRIES)
                .firstOrNull { clearOfLogo(it, widthDp, heightDp) }
                ?: Circle(if (corner.left) -4f else 104f, if (corner.top) 0f else 102f, MIN_DIAMETER)
        }
        return listOf(WELCOME_CENTER) + balls
    }

    private fun randomCircle(corner: Corner, random: Random) = Circle(
        xPercent = if (corner.left) random.range(-4f, 8f) else random.range(92f, 104f),
        yPercent = if (corner.top) random.range(0f, 40f) else random.range(60f, 102f),
        diameterDp = random.range(MIN_DIAMETER, MAX_DIAMETER)
    )

    /**
     * Bóng [c] nằm ngoài elip vùng logo và mép bóng cách mép elip ≥ [LOGO_GAP_DP] (dp, màn [widthDp] × [heightDp]).
     * Đo khoảng cách tới [ELLIPSE_SAMPLES] điểm trên viền elip (nới elip theo tỉ lệ không đủ chắc ở các góc chéo).
     */
    fun clearOfLogo(c: Circle, widthDp: Float, heightDp: Float): Boolean {
        val dx = (c.xPercent - LOGO_ZONE_X) / 100f * widthDp
        val dy = (c.yPercent - LOGO_ZONE_Y) / 100f * heightDp
        val nx = dx / LOGO_ZONE_RX_DP
        val ny = dy / LOGO_ZONE_RY_DP
        if (nx * nx + ny * ny <= 1f) return false                       // tâm bóng nằm trong elip
        val minDistance = c.diameterDp / 2f + LOGO_GAP_DP
        return (0 until ELLIPSE_SAMPLES).all { i ->
            val t = 2.0 * Math.PI * i / ELLIPSE_SAMPLES
            val ex = (LOGO_ZONE_RX_DP * Math.cos(t)).toFloat()
            val ey = (LOGO_ZONE_RY_DP * Math.sin(t)).toFloat()
            (dx - ex) * (dx - ex) + (dy - ey) * (dy - ey) >= minDistance * minDistance
        }
    }

    private const val ELLIPSE_SAMPLES = 72

    private const val MAX_TRIES = 40

    private fun Random.range(from: Float, until: Float) = from + nextFloat() * (until - from)

    /** Khóa nền của bước [step] (0..2) màn Thiết lập hồ sơ. */
    fun setupKey(step: Int): String = "setup-${step.coerceIn(0, 2)}"
}
