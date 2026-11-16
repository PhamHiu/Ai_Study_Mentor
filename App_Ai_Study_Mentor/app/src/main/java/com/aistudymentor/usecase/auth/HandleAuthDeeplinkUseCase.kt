package com.aistudymentor.usecase.auth

import android.content.Intent
import com.aistudymentor.data.repository.AuthDeeplink
import com.aistudymentor.data.repository.IAuthRepository
import javax.inject.Inject

/** Nhận deep link đăng nhập (Facebook, xác nhận email, đặt lại mật khẩu) mà MainActivity nhận được. */
class HandleAuthDeeplinkUseCase @Inject constructor(
    private val authRepository: IAuthRepository
) {
    operator fun invoke(intent: Intent): AuthDeeplink = authRepository.handleDeeplink(intent)
}
