package com.aistudymentor.usecase.auth

import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/** Xác thực mã OTP 6 số trong email đặt lại mật khẩu (F02) ⇒ có phiên ⇒ MainActivity mở màn Đặt mật khẩu mới. */
class VerifyRecoveryOtpUseCase @Inject constructor(
    private val authRepository: IAuthRepository
) {
    suspend operator fun invoke(email: String, code: String): AppResult<Unit> {
        val cleanCode = code.trim()
        if (cleanCode.length != OTP_LENGTH || !cleanCode.all { it.isDigit() }) {
            return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Mã gồm $OTP_LENGTH chữ số")
        }
        return authRepository.verifyRecoveryOtp(email.trim(), cleanCode)
    }

    private companion object {
        const val OTP_LENGTH = 6   // khớp Supabase › Providers › Email › Email OTP Length
    }
}
