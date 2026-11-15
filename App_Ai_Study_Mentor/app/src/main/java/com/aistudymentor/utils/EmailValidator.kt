package com.aistudymentor.utils

import android.util.Patterns

/** Kiểm tra định dạng email (hàm thuần — Login, Đăng ký, Quên mật khẩu dùng chung). */
object EmailValidator {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun isValid(email: String): Boolean =
        email.isNotEmpty() && runCatching { Patterns.EMAIL_ADDRESS.matcher(email).matches() }
            .getOrElse { EMAIL_REGEX.matches(email) }   // unit test JVM không có Patterns ⇒ dùng regex dự phòng
}
