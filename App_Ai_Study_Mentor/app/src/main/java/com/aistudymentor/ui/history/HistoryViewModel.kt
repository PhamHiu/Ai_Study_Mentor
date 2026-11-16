package com.aistudymentor.ui.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.usecase.history.GetFrequentTopicsUseCase
import com.aistudymentor.usecase.history.SearchHistoryUseCase
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val searchHistory: SearchHistoryUseCase,
    getFrequentTopics: GetFrequentTopicsUseCase
) : ViewModel() {
    val query = savedState.getStateFlow("history_query", "")
    val subject = savedState.getStateFlow<String?>("history_subject", null)
    private val reload = MutableStateFlow(0)

    val uiState: StateFlow<UiState<List<HistoryItemDto>>> = combine(query, subject, reload) { q, s, _ -> q to s }
        .flatMapLatest { (q, s) ->
            searchHistory(q, s)
                .map<List<HistoryItemDto>, UiState<List<HistoryItemDto>>> {
                    if (it.isEmpty()) UiState.Empty else UiState.Success(it)
                }
                .onStart { emit(UiState.Loading) }
                .catch { emit(UiState.Error("Không thể đọc lịch sử. Vui lòng thử lại.")) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    // Đang tìm/lọc thì chỉ hiện kết quả tương ứng, tránh gợi ý môn khác bên trên danh sách.
    val topics = combine(getFrequentTopics(), query, subject) { items, q, s ->
        if (q.isBlank() && s == null) items else emptyList()
    }.catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setQuery(value: String) { if (query.value != value) savedState["history_query"] = value }
    fun setSubject(value: String?) { if (subject.value != value) savedState["history_subject"] = value }
    fun retry() { reload.value++ }
}
