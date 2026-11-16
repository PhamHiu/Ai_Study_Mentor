package com.aistudymentor.usecase.auth

import com.aistudymentor.data.repository.IAuthRepository
import javax.inject.Inject

/** `true` (một lần) nếu cần mở màn Đặt mật khẩu mới — sau khi xác thực mã OTP hoặc mở link recovery. */
class ConsumePasswordRecoveryUseCase @Inject constructor(
    private val authRepository: IAuthRepository
) {
    operator fun invoke(): Boolean = authRepository.consumePasswordRecovery()
}
