package com.aistudymentor.ui.translate

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.repository.TranslationOutput
import com.aistudymentor.usecase.translate.TranslateImageUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.TranslateLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface TranslateUiState {
    data object Idle : TranslateUiState
    data class Working(val step: TranslateImageUseCase.Step) : TranslateUiState
    data class Done(val output: TranslationOutput) : TranslateUiState
    data class Failed(val message: String) : TranslateUiState
}

/**
 * Dịch thuật: cặp ngôn ngữ (luôn có tiếng Việt ở một đầu) + ảnh/văn bản đang dịch + trạng thái.
 * [foreign] là ngoại ngữ đang chọn; [toVietnamese] = true ⇒ dịch ngoại ngữ → Việt, false ⇒ Việt → ngoại ngữ.
 */
@HiltViewModel
class TranslateViewModel @Inject constructor(
    private val translateUseCase: TranslateImageUseCase
) : ViewModel() {

    private val _foreign = MutableStateFlow(TranslateLanguage.ENGLISH)
    val foreign: StateFlow<TranslateLanguage> = _foreign.asStateFlow()

    private val _toVietnamese = MutableStateFlow(false)
    val toVietnamese: StateFlow<Boolean> = _toVietnamese.asStateFlow()

    private val _imagePath = MutableStateFlow<String?>(null)
    val imagePath: StateFlow<String?> = _imagePath.asStateFlow()

    private val _state = MutableStateFlow<TranslateUiState>(TranslateUiState.Idle)
    val state: StateFlow<TranslateUiState> = _state.asStateFlow()

    val from: TranslateLanguage get() = if (_toVietnamese.value) _foreign.value else TranslateLanguage.VIETNAMESE
    val to: TranslateLanguage get() = if (_toVietnamese.value) TranslateLanguage.VIETNAMESE else _foreign.value

    fun setForeign(lang: TranslateLanguage) {
        if (lang != TranslateLanguage.VIETNAMESE) _foreign.value = lang
    }

    fun swap() {
        _toVietnamese.value = !_toVietnamese.value
    }

    fun translateImage(path: String) {
        _imagePath.value = path
        run { translateUseCase.fromImage(path, from, to) { step -> _state.value = TranslateUiState.Working(step) } }
    }

    fun translateText(text: String) {
        _imagePath.value = null
        run { translateUseCase.fromText(text, from, to) { step -> _state.value = TranslateUiState.Working(step) } }
    }

    private fun run(block: suspend () -> AppResult<TranslationOutput>) {
        _state.value = TranslateUiState.Working(TranslateImageUseCase.Step.READING)
        viewModelScope.launch {
            _state.value = when (val result = block()) {
                is AppResult.Success -> TranslateUiState.Done(result.data)
                is AppResult.Error -> TranslateUiState.Failed(result.message)
            }
        }
    }

    fun reset() {
        _imagePath.value = null
        _state.value = TranslateUiState.Idle
    }
}
