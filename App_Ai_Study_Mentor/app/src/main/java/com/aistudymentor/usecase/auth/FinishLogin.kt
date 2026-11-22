package com.aistudymentor.usecase.auth

import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult

/**
 * Bước chung sau khi đăng nhập thành công (email, Google) — 06, Mục 9.1. Không phải UseCase (luật A7),
 * chỉ là hàm dùng chung của các UseCase đăng nhập.
 *
 * Gửi FCM token đang chờ. Server báo 403 `ACCOUNT_LOCKED` ⇒ đăng xuất + báo "Tài khoản đã bị khóa", giữ Room.
 * Lỗi khác (mất mạng, server chưa chạy) ⇒ bỏ qua: app-first, không chặn đăng nhập.
 * Tải cấu hình + hồ sơ server (`loadAfterLogin`) làm ở `GetStartDestinationUseCase` — chung cho mọi kiểu đăng nhập kể cả Facebook (deep link).
 */
internal suspend fun <T> finishLogin(
    result: AppResult<T>,
    authRepository: IAuthRepository,
    syncRepository: ISyncRepository
): AppResult<T> {
    if (result !is AppResult.Success) return result
    val sync = syncRepository.sendPendingFcmToken()
    if (sync is AppResult.Error && sync.code == AppConstants.ErrorCode.ACCOUNT_LOCKED) {
        authRepository.signOut()
        return AppResult.Error(AppConstants.ErrorCode.ACCOUNT_LOCKED, "Tài khoản đã bị khóa. Vui lòng liên hệ quản trị viên.")
    }
    return result
}
