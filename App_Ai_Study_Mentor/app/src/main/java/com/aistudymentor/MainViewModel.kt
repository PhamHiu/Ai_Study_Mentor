package com.aistudymentor

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.repository.AuthDeeplink
import com.aistudymentor.usecase.auth.GetStartDestinationUseCase
import com.aistudymentor.usecase.auth.HandleAuthDeeplinkUseCase
import com.aistudymentor.usecase.auth.StartDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * ViewModel của MainActivity — chọn màn hình đầu và theo dõi phiên đăng nhập (06, Mục 7.2):
 * chưa đăng nhập ⇒ Chào mừng · chưa có cấp học ⇒ ProfileSetup · còn lại ⇒ Home.
 * Phiên hết hạn / đăng xuất ⇒ phát LOGIN ⇒ MainActivity xóa back stack, về Chào mừng.
 * Nhận deep link đăng nhập (Facebook, xác nhận email, đặt lại mật khẩu).
 */
@HiltViewModel
class MainViewModel @Inject constructor(
    getStartDestinationUseCase: GetStartDestinationUseCase,
    private val handleAuthDeeplinkUseCase: HandleAuthDeeplinkUseCase
) : ViewModel() {

    /** `null` khi chưa biết (đang khôi phục phiên) ⇒ MainActivity giữ splash. */
    val destination: StateFlow<StartDestination?> =
        getStartDestinationUseCase().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Màn đã điều hướng tới gần nhất — sống qua xoay màn hình, để MainActivity không điều hướng lại
     * (vd đang ở màn Phản hồi, xoay máy thì không bị đẩy về Home).
     */
    var handledDestination: StartDestination? = null

    /**
     * Đã nhận liên kết đặt lại mật khẩu nhưng chưa mở màn Đặt mật khẩu mới (chờ phiên đăng nhập xong).
     * Sống qua xoay màn hình.
     */
    var pendingPasswordRecovery = false

    /** Chuyển deep link cho Supabase; liên kết đặt lại mật khẩu ⇒ bật [pendingPasswordRecovery]. */
    fun handleDeeplink(intent: Intent) {
        if (handleAuthDeeplinkUseCase(intent) == AuthDeeplink.PASSWORD_RECOVERY) pendingPasswordRecovery = true
    }
}
