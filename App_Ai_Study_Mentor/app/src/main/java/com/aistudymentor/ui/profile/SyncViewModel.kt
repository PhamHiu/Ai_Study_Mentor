package com.aistudymentor.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.repository.sync.SyncStatus
import com.aistudymentor.usecase.sync.GetSyncStatusUseCase
import com.aistudymentor.usecase.sync.PushToServerUseCase
import com.aistudymentor.usecase.sync.RestoreFromServerUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Màn Đồng bộ: trạng thái D8 + "Đồng bộ" (tải lên) / "Khôi phục" (tải lại toàn bộ từ server). Kết quả hiện qua [status]. */
@HiltViewModel
class SyncViewModel @Inject constructor(
    getSyncStatus: GetSyncStatusUseCase,
    private val pushToServer: PushToServerUseCase,
    private val restoreFromServer: RestoreFromServerUseCase
) : ViewModel() {

    /** `null` = chưa đọc xong. */
    val status: StateFlow<SyncStatus?> = getSyncStatus()
        .map<SyncStatus, SyncStatus?> { it }
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Đã hẹn lượt: [online] = có mạng ⇒ chạy ngay; không ⇒ chờ mạng. */
    sealed interface Event {
        data class PushQueued(val online: Boolean) : Event
        data class RestoreQueued(val online: Boolean) : Event
    }

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    fun push() {
        viewModelScope.launch { runCatching { pushToServer() }.onSuccess { _events.send(Event.PushQueued(it)) } }
    }

    fun restore() {
        viewModelScope.launch { runCatching { restoreFromServer() }.onSuccess { _events.send(Event.RestoreQueued(it)) } }
    }
}
