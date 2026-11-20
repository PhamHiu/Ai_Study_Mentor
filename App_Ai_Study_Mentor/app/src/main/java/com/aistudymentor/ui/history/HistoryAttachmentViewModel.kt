package com.aistudymentor.ui.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.remote.dto.history.HistoryAttachmentPage
import com.aistudymentor.usecase.history.ReadHistoryAttachmentUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@HiltViewModel
class HistoryAttachmentViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val readAttachment: ReadHistoryAttachmentUseCase
) : ViewModel() {
    private val uid = savedState.get<String>("attachment_message_uid").orEmpty()
    private val _state = MutableStateFlow<UiState<HistoryAttachmentPage>>(UiState.Loading)
    val state = _state.asStateFlow()
    private var job: Job? = null
    init { retry() }

    fun retry() = load(savedState.get<Int>("attachment_page") ?: 0)
    fun move(delta: Int) {
        val page = (_state.value as? UiState.Success)?.data ?: return
        val index = page.pageIndex + delta
        if (index in 0 until page.pageCount && index != page.pageIndex) load(index)
    }
    private fun load(page: Int) {
        job?.cancel()
        savedState["attachment_page"] = page
        _state.value = UiState.Loading
        job = viewModelScope.launch {
            val result = readAttachment(uid, page)
            ensureActive()
            _state.value = when (result) {
                is AppResult.Success -> {
                    savedState["attachment_page"] = result.data.pageIndex
                    UiState.Success(result.data)
                }
                is AppResult.Error -> UiState.Error(result.message)
            }
        }
    }
}
