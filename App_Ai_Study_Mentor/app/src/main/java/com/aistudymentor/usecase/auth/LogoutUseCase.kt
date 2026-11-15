package com.aistudymentor.usecase.auth

import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/** Kết quả [LogoutUseCase]. */
sealed interface LogoutResult {
    data object Done : LogoutResult
    /** Còn [count] mục chưa sao lưu ⇒ ViewModel hỏi lại, đồng ý thì gọi với `force = true`. */
    data class PendingData(val count: Int) : LogoutResult
}

/**
 * Đăng xuất (F02; 06, Mục 5.2 · 11, Mục 3.3).
 * Còn mục chưa sao lưu và chưa `force` ⇒ [LogoutResult.PendingData]. Đăng xuất GIỮ Room: đăng nhập lại
 * đúng user thì dùng tiếp; đăng nhập user khác thì `ISyncRepository.prepareForUser` mới xóa.
 * Giai đoạn Đồng bộ: thử đồng bộ ngay trước khi đếm.
 */
class LogoutUseCase @Inject constructor(
    private val authRepository: IAuthRepository,
    private val syncRepository: ISyncRepository
) {
    suspend operator fun invoke(force: Boolean = false): AppResult<LogoutResult> {
        if (!force) {
            val pending = syncRepository.pendingCount()
            if (pending > 0) return AppResult.Success(LogoutResult.PendingData(pending))
        }
        return when (val result = authRepository.signOut()) {
            is AppResult.Success -> AppResult.Success(LogoutResult.Done)
            is AppResult.Error -> result
        }
    }
}
