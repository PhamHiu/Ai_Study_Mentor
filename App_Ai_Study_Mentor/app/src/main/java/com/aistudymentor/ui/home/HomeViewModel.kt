package com.aistudymentor.ui.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.home.GetHomeSummaryUseCase
import com.aistudymentor.usecase.home.HomeSummary
import com.aistudymentor.usecase.history.SearchHistoryUseCase
import com.aistudymentor.usecase.profile.GetProfileUseCase
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val getHomeSummary: GetHomeSummaryUseCase,
    getProfile: GetProfileUseCase,
    searchHistory: SearchHistoryUseCase,
    getHomeUsage: com.aistudymentor.usecase.home.GetHomeUsageUseCase,
    getEquippedAvatar: com.aistudymentor.usecase.gamification.GetEquippedAvatarUseCase
) : ViewModel() {
    private val reload = MutableStateFlow(0)
    val usage = reload.flatMapLatest { getHomeUsage().map { it as com.aistudymentor.data.repository.HomeUsage? }
        .catch { emit(null) } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val avatar = getEquippedAvatar().catch { emit(com.aistudymentor.usecase.gamification.EquippedAvatar()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000),
            com.aistudymentor.usecase.gamification.EquippedAvatar())
    val displayName = getProfile().map { it?.displayName?.trim()?.takeIf(String::isNotEmpty) }
        .catch { emit(null) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val recent = searchHistory().map { it.take(3) }.catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val uiState: StateFlow<UiState<HomeSummary>> = reload.flatMapLatest {
        flow<UiState<HomeSummary>> {
            emit(UiState.Loading)
            emitAll(getHomeSummary().map { summary ->
                if (summary == null) UiState.Empty else UiState.Success(summary)
            })
        }.catch { emit(UiState.Error("Không thể đọc dữ liệu học tập. Vui lòng thử lại.")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    val scrollY: Int get() = savedState["home_scroll_y"] ?: 0
    fun saveScrollPosition(value: Int) { savedState["home_scroll_y"] = value.coerceAtLeast(0) }
    fun retry() { reload.value++ }
}
