package com.aistudymentor.usecase.auth

import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.EmailValidator
import javax.inject.Inject

/** Gửi email đặt lại mật khẩu (F02; SDD D10 — chức năng sẵn có của Supabase Auth). */
class ResetPasswordUseCase @Inject constructor(
    private val authRepository: IAuthRepository
) {
    suspend operator fun invoke(email: String): AppResult<Unit> {
        val cleanEmail = email.trim()
        if (!EmailValidator.isValid(cleanEmail)) return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Email không hợp lệ")
        return authRepository.sendPasswordReset(cleanEmail)
    }
}
