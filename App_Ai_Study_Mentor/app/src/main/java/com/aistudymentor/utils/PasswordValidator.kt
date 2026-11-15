package com.aistudymentor.utils

/**
 * Độ mạnh mật khẩu (F42; 06, Mục 4 — hàm thuần, test được trên JVM).
 * 4 tiêu chí giống prototype (`document/prototype`, màn Đăng ký): ≥ 8 ký tự · chữ in hoa · chữ số · ký tự đặc biệt.
 */
object PasswordValidator {

    /** Số tiêu chí tối thiểu để được tạo tài khoản / đổi mật khẩu (mức "Khá mạnh"). */
    const val MIN_SCORE = 3

    /**
     * @param criteria đúng thứ tự: [độ dài, in hoa, chữ số, ký tự đặc biệt]
     * @param score số tiêu chí đạt (0–4)
     */
    data class Strength(val criteria: List<Boolean>, val score: Int) {
        val isAcceptable: Boolean get() = score >= MIN_SCORE
    }

    fun evaluate(password: String): Strength {
        val criteria = listOf(
            password.length >= 8,
            password.any { it.isUpperCase() },
            password.any { it.isDigit() },
            password.any { !it.isLetterOrDigit() }
        )
        return Strength(criteria, criteria.count { it })
    }
}
