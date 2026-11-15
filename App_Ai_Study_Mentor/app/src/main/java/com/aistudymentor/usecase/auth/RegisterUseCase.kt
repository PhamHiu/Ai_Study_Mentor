package com.aistudymentor.usecase.auth

import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.EmailValidator
import com.aistudymentor.utils.PasswordValidator
import javax.inject.Inject

/**
 * Đăng ký tài khoản bằng email (F01, F42; 06, Mục 5.2).
 *
 * Luật nghiệp vụ: tên hiển thị không rỗng (≤ 100 ký tự — `users.display_name`), email hợp lệ,
 * mật khẩu đạt mức "Khá mạnh" ([PasswordValidator.MIN_SCORE]), nhập lại khớp, đã đồng ý điều khoản.
 * @return `true` nếu phải mở email xác nhận trước khi đăng nhập.
 */
class RegisterUseCase @Inject constructor(
    private val authRepository: IAuthRepository
) {
    suspend operator fun invoke(
        displayName: String,
        email: String,
        password: String,
        confirmPassword: String,
        acceptedTerms: Boolean
    ): AppResult<Boolean> {
        val name = displayName.trim()
        val cleanEmail = email.trim()
        val error = when {
            name.isEmpty() -> "Vui lòng nhập tên hiển thị"
            name.length > MAX_NAME -> "Tên hiển thị tối đa $MAX_NAME ký tự"
            !EmailValidator.isValid(cleanEmail) -> "Email không hợp lệ"
            !PasswordValidator.evaluate(password).isAcceptable -> "Mật khẩu chưa đủ mạnh"
            password != confirmPassword -> "Mật khẩu nhập lại không khớp"
            !acceptedTerms -> "Vui lòng đồng ý Điều khoản sử dụng"
            else -> null
        }
        if (error != null) return AppResult.Error(AppConstants.ErrorCode.VALIDATION, error)
        return authRepository.signUp(cleanEmail, password, name)
    }

    private companion object { const val MAX_NAME = 100 }
}
