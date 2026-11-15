package com.aistudymentor.usecase.auth

import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAuthRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Trả `Flow` trạng thái phiên đăng nhập (06, Mục 5.2 — `ObserveSessionUseCase`). */
class ObserveSessionUseCase @Inject constructor(
    private val authRepository: IAuthRepository
) {
    operator fun invoke(): Flow<AuthState> = authRepository.observeSession()
}
