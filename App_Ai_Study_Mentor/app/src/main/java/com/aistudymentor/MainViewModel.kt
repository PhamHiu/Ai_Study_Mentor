package com.aistudymentor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.auth.GetStartDestinationUseCase
import com.aistudymentor.usecase.auth.StartDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * ViewModel của MainActivity — chọn màn hình đầu và theo dõi phiên đăng nhập (06, Mục 7.2):
 * chưa đăng nhập ⇒ Login · chưa có cấp học ⇒ ProfileSetup · còn lại ⇒ Home.
 * Phiên hết hạn / đăng xuất ⇒ phát LOGIN ⇒ MainActivity xóa back stack, về Login.
 */
@HiltViewModel
class MainViewModel @Inject constructor(
    getStartDestinationUseCase: GetStartDestinationUseCase
) : ViewModel() {

    /** `null` khi chưa biết (đang khôi phục phiên) ⇒ MainActivity giữ splash. */
    val destination: StateFlow<StartDestination?> =
        getStartDestinationUseCase().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Màn đã điều hướng tới gần nhất — sống qua xoay màn hình, để MainActivity không điều hướng lại
     * (vd đang ở màn Phản hồi, xoay máy thì không bị đẩy về Home).
     */
    var handledDestination: StartDestination? = null
}
