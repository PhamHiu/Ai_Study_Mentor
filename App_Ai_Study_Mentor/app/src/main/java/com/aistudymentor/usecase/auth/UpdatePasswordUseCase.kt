package com.aistudymentor.usecase.auth

import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.PasswordValidator
import javax.inject.Inject

/** Đặt mật khẩu mới sau khi mở liên kết trong email (F02). Cùng luật độ mạnh với Đăng ký (F42). */
class UpdatePasswordUseCase @Inject constructor(
    private val authRepository: IAuthRepository
) {
    suspend operator fun invoke(password: String, confirmPassword: String): AppResult<Unit> {
        val error = when {
            !PasswordValidator.evaluate(password).isAcceptable -> "Mật khẩu chưa đủ mạnh"
            password != confirmPassword -> "Mật khẩu nhập lại không khớp"
            else -> null
        }
        if (error != null) return AppResult.Error(AppConstants.ErrorCode.VALIDATION, error)
        return authRepository.updatePassword(password)
    }
}
