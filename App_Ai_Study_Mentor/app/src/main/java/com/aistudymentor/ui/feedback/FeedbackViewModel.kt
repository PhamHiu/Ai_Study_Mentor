package com.aistudymentor.ui.feedback

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.feedback.SendFeedbackUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * [Bước 8 — ViewModel] Màn Gửi phản hồi (F59; 06, Mục 10).
 *
 * Mẫu chung cho mọi ViewModel (06, Mục 2.4):
 * - `uiState`: trạng thái hiện tại của màn hình (Idle / Loading / Success / Error).
 * - `message`: thông báo 1 lần (Toast).
 * - Chỉ gọi UseCase (luật A2); không giữ View / Context.
 */
@HiltViewModel
class FeedbackViewModel @Inject constructor(
    private val sendFeedbackUseCase: SendFeedbackUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<Long>>(UiState.Idle)
    val uiState: StateFlow<UiState<Long>> = _uiState.asStateFlow()

    // replay = 1: Fragment đóng màn ngay sau Success vẫn kịp nhận thông báo
    private val _message = MutableSharedFlow<String>(replay = 1)
    val message: SharedFlow<String> = _message.asSharedFlow()

    /** Người dùng bấm "Gửi". */
    fun send(category: String, content: String) {
        // Kiểm tra nhanh ở ViewModel để báo lỗi ngay dưới ô nhập (luật đầy đủ nằm trong UseCase)
        if (content.isBlank()) {
            _uiState.value = UiState.Error("Nội dung không được để trống")
            return
        }
        if (_uiState.value is UiState.Loading) return    // chặn bấm 2 lần

        viewModelScope.launch {
            _uiState.value = UiState.Loading
            when (val result = sendFeedbackUseCase(category, content)) {
                is AppResult.Success -> {
                    _message.emit("Đã ghi nhận phản hồi, cảm ơn bạn!")   // đã lưu máy; gửi lên server khi có mạng
                    _uiState.value = UiState.Success(result.data)
                }
                is AppResult.Error -> _uiState.value = UiState.Error(result.message)
            }
        }
    }
}
