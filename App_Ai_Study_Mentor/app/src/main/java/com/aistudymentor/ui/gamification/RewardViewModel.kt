package com.aistudymentor.ui.gamification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.remote.dto.gamification.XpStatusDto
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
    val equipped: EquippedAvatar = EquippedAvatar(),
    /** Ảnh đại diện đang dùng (giống Home / Cá nhân): ảnh tự chọn > avatar phần thưởng > ảnh mạng xã hội > hình người. */
    val avatarImage: com.aistudymentor.usecase.profile.AvatarImage = com.aistudymentor.usecase.profile.AvatarImage.Default,
    val equipping: Boolean = false,
    val theme: com.aistudymentor.utils.RewardTheme = com.aistudymentor.utils.RewardTheme.DEFAULT,
    val changingTheme: Boolean = false,
    val achievements: List<com.aistudymentor.data.remote.dto.gamification.AchievementDto> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RewardViewModel @Inject constructor(
    private val getXpStatus: GetXpStatusUseCase,
    private val getRewards: GetRewardsUseCase,
    private val claimReward: ClaimRewardUseCase,
    private val getEquippedAvatar: GetEquippedAvatarUseCase,
    private val equipAvatar: EquipAvatarUseCase,
    private val getEquippedTheme: GetEquippedThemeUseCase,
    private val equipTheme: EquipThemeUseCase,
    private val getAchievements: GetAchievementsUseCase,
    private val observeAvatarImage: com.aistudymentor.usecase.profile.ObserveAvatarImageUseCase
) : ViewModel() {
    private val reload = MutableStateFlow(0)
    private val pending = MutableStateFlow<Set<Long>>(emptySet())
    private val equipping = MutableStateFlow(false)
    private val changingTheme = MutableStateFlow(false)
    private val events = Channel<String>(Channel.BUFFERED)
    val message = events.receiveAsFlow()

    private val content = reload.flatMapLatest {
        flow<UiState<RewardContent>> {
            emit(UiState.Loading)
            // combine tối đa 5 luồng có kiểu ⇒ ghép thêm ảnh đại diện ở ngoài
            emitAll(combine(
                combine(getXpStatus(), getRewards(), getEquippedAvatar(), getEquippedTheme(), getAchievements()) { xp, rewards, equipped, theme, achievements ->
                    if (xp == null) null else RewardContent(xp, rewards, equipped = equipped, theme = theme, achievements = achievements)
                },
                observeAvatarImage()
            ) { content, avatar ->
                if (content == null) UiState.Empty else UiState.Success(content.copy(avatarImage = avatar))
            })
        }.catch { emit(UiState.Error("Không thể đọc phần thưởng. Vui lòng thử lại.")) }
    }

    val uiState: StateFlow<UiState<RewardContent>> = combine(content, pending, equipping, changingTheme) { state, ids, applying, themePending ->
        if (state is UiState.Success) UiState.Success(state.data.copy(claiming = ids, equipping = applying, changingTheme = themePending)) else state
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

    fun equip(rewardId: Long?) {
        if (equipping.value || changingTheme.value) return
        val current = (uiState.value as? UiState.Success)?.data ?: return
        if (rewardId == null) {
            if (!current.equipped.canReset) return
        } else {
            val item = current.rewards.firstOrNull { it.reward.rewardId == rewardId } ?: return
            val avatar = com.aistudymentor.utils.RewardAvatar.fromValue(item.reward.rewardValue)
            if (item.availability != RewardAvailability.CLAIMED || item.reward.rewardType != "avatar" ||
                avatar == null || current.equipped.avatar == avatar) return
        }
        equipping.value = true
        viewModelScope.launch {
            try {
                when (val result = equipAvatar(rewardId)) {
                    is AppResult.Success -> events.send("Đã cập nhật ảnh đại diện.")
                    is AppResult.Error -> events.send(result.message)
                }
            } finally { equipping.value = false }
        }
    }

    fun useTheme(rewardId: Long?) {
        if (changingTheme.value || equipping.value) return
        val current = (uiState.value as? UiState.Success)?.data ?: return
        if (rewardId == null) {
            if (current.theme == com.aistudymentor.utils.RewardTheme.DEFAULT) return
        } else {
            val item = current.rewards.firstOrNull { it.reward.rewardId == rewardId } ?: return
            val theme = com.aistudymentor.utils.RewardTheme.fromRewardValue(item.reward.rewardValue)
            if (item.availability != RewardAvailability.CLAIMED || item.reward.rewardType != "theme" ||
                theme == null || current.theme == theme) return
        }
        changingTheme.value = true
        viewModelScope.launch {
            try {
                when (val result = equipTheme(rewardId)) {
                    is AppResult.Success -> events.send("Đã cập nhật giao diện.")
                    is AppResult.Error -> events.send(result.message)
                }
            } finally { changingTheme.value = false }
        }
    }

    fun retry() { reload.value++ }
}
