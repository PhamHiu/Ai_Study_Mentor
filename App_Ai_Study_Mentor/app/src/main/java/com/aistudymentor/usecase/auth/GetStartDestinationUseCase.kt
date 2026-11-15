package com.aistudymentor.usecase.auth

import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.data.repository.IAuthRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Màn hình app phải mở (06, Mục 7.2). */
enum class StartDestination { LOGIN, PROFILE_SETUP, HOME }

/**
 * Quyết định màn hình đầu và theo dõi thay đổi về sau (06, Mục 7.2):
 * - Chưa đăng nhập / hết phiên ⇒ [StartDestination.LOGIN]
 * - Đã đăng nhập nhưng hồ sơ chưa có cấp học ⇒ [StartDestination.PROFILE_SETUP]
 * - Còn lại ⇒ [StartDestination.HOME]
 *
 * Bỏ qua trạng thái `Loading` (đang khôi phục phiên) — MainActivity giữ splash tới khi có kết quả.
 * Đã đăng nhập ⇒ bảo đảm Room có hồ sơ (phiên khôi phục lúc mở app chưa qua LoginUseCase).
 */
class GetStartDestinationUseCase @Inject constructor(
    private val authRepository: IAuthRepository,
    private val accountRepository: IAccountRepository
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(): Flow<StartDestination> =
        authRepository.observeSession()
            .filter { it !is AuthState.Loading }
            .flatMapLatest { session ->
                when (session) {
                    is AuthState.LoggedIn -> flow {
                        accountRepository.ensureLocalProfile(session.userUid, session.email)
                        emitAll(accountRepository.observeProfile().map { profile ->
                            if (profile?.educationLevel == null) StartDestination.PROFILE_SETUP else StartDestination.HOME
                        })
                    }
                    else -> flowOf(StartDestination.LOGIN)
                }
            }
            .distinctUntilChanged()
}
