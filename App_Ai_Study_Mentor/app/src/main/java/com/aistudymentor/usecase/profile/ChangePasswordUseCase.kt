package com.aistudymentor.usecase.profile

import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.PasswordValidator
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Đổi mật khẩu khi đang đăng nhập (màn Bảo mật, F42). Cùng luật độ mạnh với Đăng ký.
 * Supabase kiểm tra mật khẩu hiện tại trong cùng yêu cầu cập nhật của phiên đang đăng nhập.
 */
class ChangePasswordUseCase @Inject constructor(
    private val authRepository: IAuthRepository,
    private val accountRepository: IAccountRepository
) {
    suspend operator fun invoke(currentPassword: String, newPassword: String, confirmPassword: String): AppResult<Unit> {
        val error = when {
            currentPassword.isEmpty() -> "Vui lòng nhập mật khẩu hiện tại"
            !PasswordValidator.evaluate(newPassword).isAcceptable -> "Mật khẩu mới chưa đủ mạnh"
            newPassword != confirmPassword -> "Mật khẩu nhập lại không khớp"
            newPassword == currentPassword -> "Mật khẩu mới phải khác mật khẩu hiện tại"
            else -> null
        }
        if (error != null) return AppResult.Error(AppConstants.ErrorCode.VALIDATION, error)

        val uid = accountRepository.observeProfile().first()?.userUid
            ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy tài khoản trên máy.")
        return authRepository.changePassword(uid, currentPassword, newPassword)
    }
}
