package com.aistudymentor.usecase.auth

import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/** Đăng nhập bằng Facebook (F02): mở trình duyệt. Phiên về sau qua deep link ⇒ `MainViewModel` tự chuyển màn. */
class LoginWithFacebookUseCase @Inject constructor(
    private val authRepository: IAuthRepository
) {
    suspend operator fun invoke(): AppResult<Unit> = authRepository.signInWithFacebook()
}
