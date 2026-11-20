package com.aistudymentor.ui.auth

/**
 * Vị trí 4 vòng tròn nền của từng màn auth (prototype v4.3 — `AU_BG`). Hàm thuần, test được trên JVM.
 * Mỗi vòng: tâm x, y theo % kích thước màn và đường kính tính bằng dp.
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

    private fun of(vararg v: Int) = v.toList().chunked(3).map { (x, y, d) -> Circle(x.toFloat(), y.toFloat(), d.toFloat()) }

    private val layouts = mapOf(
        WELCOME to of(50, 44, 300, 0, 8, 170, 2, 100, 210, 100, 96, 170),
        LOGIN to of(0, 0, 230, 100, 24, 152, 4, 100, 180, 102, 98, 160),
        REGISTER to of(100, 4, 230, 0, 34, 150, 100, 100, 200, 4, 92, 140),
        FORGOT to of(86, 0, 240, 0, 24, 130, 8, 98, 200, 100, 78, 150),
        NEW_PASSWORD to of(100, 10, 220, 0, 30, 140, 0, 96, 200, 100, 100, 160),
        OTP to of(0, 14, 210, 100, 8, 150, 100, 96, 190, 0, 100, 150),
        SETUP_0 to of(100, 18, 230, 0, 4, 160, 2, 92, 170, 104, 100, 180),
        SETUP_1 to of(0, 20, 220, 100, 2, 170, 100, 90, 180, 0, 100, 170),
        SETUP_2 to of(96, 0, 250, 0, 40, 140, 6, 100, 200, 100, 92, 150),
    )

    /** Bố cục của màn [key]; khóa lạ ⇒ dùng bố cục của Đăng nhập (giống prototype). */
    fun layoutFor(key: String?): List<Circle> = layouts[key] ?: layouts.getValue(LOGIN)

    /** Khóa nền của bước [step] (0..2) màn Thiết lập hồ sơ. */
    fun setupKey(step: Int): String = "setup-${step.coerceIn(0, 2)}"
}
