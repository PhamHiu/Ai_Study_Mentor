package com.aistudymentor.ui.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.usecase.history.GetHistoryLibraryUseCase
import com.aistudymentor.usecase.history.HistoryLibrary
import com.aistudymentor.usecase.history.HistorySubject
import com.aistudymentor.usecase.history.SearchHistoryUseCase
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import javax.inject.Inject

enum class HistoryTab { ALL, BOOKMARKS, SUBJECTS }

data class HistoryScreen(
    val rows: List<HistoryItemDto>,
    val subjects: List<HistorySubject>,
    val visibleSubjects: List<HistorySubject>,
    val totalCount: Int,
    val tab: HistoryTab,
    val selectedSubject: String?
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val searchHistory: SearchHistoryUseCase,
    getLibrary: GetHistoryLibraryUseCase
) : ViewModel() {
    val query = savedState.getStateFlow("history_query", "")
    val subject = savedState.getStateFlow<String?>("history_subject", null)
    private val savedTab = savedState.getStateFlow("history_tab", HistoryTab.ALL.name)
    private val reload = MutableStateFlow(0)
    val tab = savedTab.map { runCatching { HistoryTab.valueOf(it) }.getOrDefault(HistoryTab.ALL) }

    private val library: StateFlow<UiState<HistoryLibrary>> = reload.flatMapLatest {
        getLibrary().map<HistoryLibrary, UiState<HistoryLibrary>> { UiState.Success(it) }
            .onStart { emit(UiState.Loading) }
            .catch { emit(UiState.Error("Không thể đọc thư viện. Vui lòng thử lại.")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    private val matches = combine(query, reload) { q, _ -> q }.flatMapLatest { q ->
        searchHistory(q).map<List<HistoryItemDto>, UiState<List<HistoryItemDto>>> { UiState.Success(it) }
            .onStart { emit(UiState.Loading) }
            .catch { emit(UiState.Error("Không thể đọc lịch sử. Vui lòng thử lại.")) }
    }

    val uiState: StateFlow<UiState<HistoryScreen>> =
        combine(library, matches, subject, tab) { overview, result, selected, currentTab ->
            when {
                overview is UiState.Error -> overview
                result is UiState.Error -> result
                overview is UiState.Success && result is UiState.Success -> {
                    val keys = result.data.mapTo(mutableSetOf()) { it.subject.orEmpty().trim() }
                    val rows = result.data.filter {
                        (selected == null || it.subject.orEmpty().trim() == selected) &&
                            (currentTab != HistoryTab.BOOKMARKS || it.hasBookmark)
                    }
                    UiState.Success(HistoryScreen(rows, overview.data.subjects,
                        overview.data.subjects.filter { it.key in keys },
                        overview.data.items.size, currentTab, selected))
                }
                else -> UiState.Loading
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    fun setQuery(value: String) { if (query.value != value) savedState["history_query"] = value }
    fun setSubject(value: String?) { if (subject.value != value) savedState["history_subject"] = value }
    fun setTab(value: HistoryTab) { if (savedTab.value != value.name) savedState["history_tab"] = value.name }
    fun openSubject(value: String) {
        setSubject(value)
        setTab(HistoryTab.ALL)
    }
    fun retry() { reload.value++ }
}
