package com.aistudymentor.usecase.auth

import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAuthRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Email của phiên đăng nhập hiện tại (F02 — màn Đặt mật khẩu mới hiện "Tạo mật khẩu mới cho <email>").
 * Đọc từ [IAuthRepository.observeSession] (bỏ qua trạng thái đang khôi phục phiên). Chưa đăng nhập / email rỗng ⇒ `null`.
 */
class GetSessionEmailUseCase @Inject constructor(
    private val authRepository: IAuthRepository
) {
    suspend operator fun invoke(): String? =
        (authRepository.observeSession().first { it !is AuthState.Loading } as? AuthState.LoggedIn)
            ?.email?.takeIf { it.isNotBlank() }
}
