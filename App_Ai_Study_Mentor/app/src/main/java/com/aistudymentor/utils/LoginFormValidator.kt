package com.aistudymentor.utils

/**
 * Kiểm tra form Đăng nhập phía app trước khi gọi Supabase (F02 — prototype v4.3 `auLogin`).
 * Hàm thuần, test được trên JVM. Thứ tự và thông báo đúng như prototype; báo lỗi cho ĐÚNG ô sai.
 */
object LoginFormValidator {

    enum class Field { EMAIL, PASSWORD }

    data class FieldError(val field: Field, val message: String)

    const val EMAIL_EMPTY = "Vui lòng nhập email."
    const val EMAIL_INVALID = "Email chưa đúng định dạng."
    const val PASSWORD_EMPTY = "Vui lòng nhập mật khẩu."

    /** @return lỗi đầu tiên gặp phải, hoặc `null` nếu hợp lệ. Email được bỏ khoảng trắng hai đầu. */
    fun validate(email: String, password: String): FieldError? {
        val cleanEmail = email.trim()
        return when {
            cleanEmail.isEmpty() -> FieldError(Field.EMAIL, EMAIL_EMPTY)
            !EmailValidator.isValid(cleanEmail) -> FieldError(Field.EMAIL, EMAIL_INVALID)
            password.isEmpty() -> FieldError(Field.PASSWORD, PASSWORD_EMPTY)
            else -> null
        }
    }
}
