package com.aistudymentor.ui.game

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.game.GameCard
import com.aistudymentor.usecase.game.GetGameStagesUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** [Bước 8 — ViewModel] Bản đồ 3 màn của 1 game Standard (prototype "Bản đồ 3 màn"). */
@HiltViewModel
class StageListViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    getGameStagesUseCase: GetGameStagesUseCase
) : ViewModel() {

    private val gameLocalId: Long = savedStateHandle[AppConstants.NavArgs.GAME_ID] ?: 0L

    val uiState: StateFlow<UiState<GameCard>> = getGameStagesUseCase(gameLocalId)
        .map<GameCard?, UiState<GameCard>> { game -> if (game == null) UiState.Error("Không tìm thấy trò chơi") else UiState.Success(game) }
        .catch { emit(UiState.Error("Không đọc được trò chơi")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)
}
