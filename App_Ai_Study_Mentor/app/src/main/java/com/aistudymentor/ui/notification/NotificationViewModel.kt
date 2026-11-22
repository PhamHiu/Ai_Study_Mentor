package com.aistudymentor.ui.notification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.local.entity.NotificationEntity
import com.aistudymentor.usecase.notification.MarkNotificationReadUseCase
import com.aistudymentor.usecase.notification.ObserveNotificationsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Màn Thông báo (F38–F41): danh sách từ Room; chạm thông báo chưa đọc ⇒ đã đọc. */
@HiltViewModel
class NotificationViewModel @Inject constructor(
    observeNotifications: ObserveNotificationsUseCase,
    private val markRead: MarkNotificationReadUseCase
) : ViewModel() {

    sealed interface State {
        data object Loading : State
        data object Empty : State
        data class Ready(val items: List<NotificationEntity>) : State
    }

    val state: StateFlow<State> = observeNotifications()
        .map<List<NotificationEntity>, State> { if (it.isEmpty()) State.Empty else State.Ready(it) }
        .catch { emit(State.Empty) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), State.Loading)

    fun onClick(item: NotificationEntity) {
        if (item.isRead) return
        viewModelScope.launch { markRead(item.uid) }
    }
}
