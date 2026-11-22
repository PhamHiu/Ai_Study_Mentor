package com.aistudymentor.usecase.profile

import com.aistudymentor.data.repository.IAuthRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Ảnh tài khoản Google / Facebook cho avatar Hồ sơ khi chưa dùng avatar phần thưởng; đăng nhập email ⇒ `null`. */
class GetAccountPhotoUseCase @Inject constructor(private val authRepository: IAuthRepository) {
    operator fun invoke(): Flow<String?> = authRepository.observeAccountPhotoUrl()
}
