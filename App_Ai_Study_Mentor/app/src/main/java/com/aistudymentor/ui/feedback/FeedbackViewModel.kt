package com.aistudymentor.ui.feedback

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.feedback.SendFeedbackUseCase
import com.aistudymentor.utils.AppConstants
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
 *
 * Ảnh minh họa: chỉ giữ danh sách URI để xem trước (qua xoay màn hình), TẠM CHƯA gửi lên server.
 */
@HiltViewModel
class FeedbackViewModel @Inject constructor(
    private val sendFeedbackUseCase: SendFeedbackUseCase
) : ViewModel() {

    /** Ô nhập đang có lỗi (để Fragment báo đúng chỗ). */
    enum class Field { TITLE, CONTENT }
    data class FieldError(val field: Field, val message: String)

    private val _uiState = MutableStateFlow<UiState<Long>>(UiState.Idle)
    val uiState: StateFlow<UiState<Long>> = _uiState.asStateFlow()

    private val _fieldError = MutableStateFlow<FieldError?>(null)
    val fieldError: StateFlow<FieldError?> = _fieldError.asStateFlow()

    private val _images = MutableStateFlow<List<String>>(emptyList())
    val images: StateFlow<List<String>> = _images.asStateFlow()

    // replay = 1: Fragment đóng màn ngay sau Success vẫn kịp nhận thông báo
    private val _message = MutableSharedFlow<String>(replay = 1)
    val message: SharedFlow<String> = _message.asSharedFlow()

    /** Thêm ảnh vừa chọn (bỏ trùng); quá [AppConstants.Feedback.MAX_IMAGES] ⇒ giữ phần đầu và báo. */
    fun addImages(uris: List<String>) {
        val merged = (_images.value + uris).distinct()
        _images.value = merged.take(AppConstants.Feedback.MAX_IMAGES)
        if (merged.size > AppConstants.Feedback.MAX_IMAGES) {
            viewModelScope.launch { _message.emit("Tối đa ${AppConstants.Feedback.MAX_IMAGES} ảnh") }
        }
    }

    fun removeImage(uri: String) {
        _images.value = _images.value - uri
    }

    /** Người dùng bấm "Gửi". */
    fun send(category: String, title: String, content: String) {
        if (_uiState.value is UiState.Loading) return    // chặn bấm 2 lần
        // Kiểm tra nhanh ở ViewModel để báo lỗi ngay dưới đúng ô nhập (luật đầy đủ nằm trong UseCase)
        val quick = when {
            title.isBlank() -> FieldError(Field.TITLE, SendFeedbackUseCase.TITLE_EMPTY)
            ':' in title -> FieldError(Field.TITLE, SendFeedbackUseCase.TITLE_COLON)
            content.isBlank() -> FieldError(Field.CONTENT, SendFeedbackUseCase.CONTENT_EMPTY)
            else -> null
        }
        _fieldError.value = quick
        if (quick != null) return

        viewModelScope.launch {
            _uiState.value = UiState.Loading
            when (val result = sendFeedbackUseCase(category, title, content)) {
                is AppResult.Success -> {
                    _message.emit("Đã ghi nhận phản hồi, cảm ơn bạn!")   // đã lưu máy; gửi lên server khi có mạng
                    _uiState.value = UiState.Success(result.data)
                }
                is AppResult.Error -> {
                    _fieldError.value = FieldError(Field.CONTENT, result.message)
                    _uiState.value = UiState.Error(result.message)
                }
            }
        }
    }
}
