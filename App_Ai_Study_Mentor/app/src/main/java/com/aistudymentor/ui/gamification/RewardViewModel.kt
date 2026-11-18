package com.aistudymentor.ui.gamification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.remote.dto.gamification.XpStatusDto
import com.aistudymentor.data.remote.dto.gamification.AchievementDto
import com.aistudymentor.usecase.gamification.*
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RewardContent(
    val xp: XpStatusDto,
    val rewards: List<RewardItem>,
    val claiming: Set<Long> = emptySet(),
    val achievements: List<AchievementDto> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RewardViewModel @Inject constructor(
    private val getXpStatus: GetXpStatusUseCase,
    private val getRewards: GetRewardsUseCase,
    private val claimReward: ClaimRewardUseCase,
    private val getAchievements: GetAchievementsUseCase
) : ViewModel() {
    private val reload = MutableStateFlow(0)
    private val pending = MutableStateFlow<Set<Long>>(emptySet())
    private val events = Channel<String>(Channel.BUFFERED)
    val message = events.receiveAsFlow()

    private val content = reload.flatMapLatest {
        flow<UiState<RewardContent>> {
            emit(UiState.Loading)
            emitAll(combine(getXpStatus(), getRewards(), getAchievements()) { xp, rewards, achievements ->
                if (xp == null) UiState.Empty else UiState.Success(RewardContent(xp, rewards, achievements = achievements))
            })
        }.catch { emit(UiState.Error("Không thể đọc phần thưởng. Vui lòng thử lại.")) }
    }

    val uiState: StateFlow<UiState<RewardContent>> = combine(content, pending) { state, ids ->
        if (state is UiState.Success) UiState.Success(state.data.copy(claiming = ids)) else state
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    fun claim(rewardId: Long) {
        if (rewardId in pending.value) return
        val current = (uiState.value as? UiState.Success)?.data ?: return
        if (current.rewards.none { it.reward.rewardId == rewardId && it.availability == RewardAvailability.AVAILABLE }) return
        pending.value += rewardId
        viewModelScope.launch {
            try {
                when (val result = claimReward(rewardId)) {
                    is AppResult.Success -> events.send("Đã nhận phần thưởng vào bộ sưu tập.")
                    is AppResult.Error -> events.send(result.message)
                }
            } finally { pending.value -= rewardId }
        }
    }

    fun retry() { reload.value++ }
}
