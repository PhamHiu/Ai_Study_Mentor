package com.aistudymentor.ui.gamification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.remote.dto.gamification.LeaderboardDto
import com.aistudymentor.usecase.gamification.GetLeaderboardUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** F37 — tải bảng xếp hạng tuần mỗi lần mở màn (không lưu Room). Chưa ai có XP tuần ⇒ Empty; lỗi mạng ⇒ Error + Thử lại. */
@HiltViewModel
class LeaderboardViewModel @Inject constructor(
    private val getLeaderboard: GetLeaderboardUseCase
) : ViewModel() {
    private val _uiState = MutableStateFlow<UiState<LeaderboardDto>>(UiState.Loading)
    val uiState: StateFlow<UiState<LeaderboardDto>> = _uiState.asStateFlow()
    private var job: Job? = null

    init { load() }

    fun retry() = load()

    private fun load() {
        if (job?.isActive == true) return
        _uiState.value = UiState.Loading
        job = viewModelScope.launch {
            _uiState.value = when (val result = getLeaderboard()) {
                is AppResult.Success ->
                    if (result.data.entries.isEmpty() && result.data.myEntry == null) UiState.Empty
                    else UiState.Success(result.data)
                is AppResult.Error -> UiState.Error(result.message)
            }
        }
    }
}
