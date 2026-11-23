package com.aistudymentor.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.repository.sync.SyncStatus
import com.aistudymentor.usecase.sync.GetSyncStatusUseCase
import com.aistudymentor.usecase.sync.PushToServerUseCase
import com.aistudymentor.usecase.sync.RestoreFromServerUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Màn Đồng bộ: trạng thái D8 + "Đồng bộ" (tải lên) / "Khôi phục" (tải lại toàn bộ từ server). Kết quả hiện qua [status]. */
@HiltViewModel
class SyncViewModel @Inject constructor(
    private val getSyncStatus: GetSyncStatusUseCase,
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
        /** Lượt tải lên đã chạy xong: [success] = không lỗi và không còn mục lỗi. */
        data class PushDone(val success: Boolean) : Event
        /** Lượt khôi phục đã chạy xong: [success] = không lỗi. */
        data class RestoreDone(val success: Boolean) : Event
    }

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    fun push() {
        viewModelScope.launch {
            val online = runCatching { pushToServer() }.getOrElse { return@launch }
            _events.send(Event.PushQueued(online))
            if (online) awaitRunEnd()?.let { _events.send(Event.PushDone(it.lastError == null && it.failed == 0)) }
        }
    }

    /** Chờ lượt WorkManager bắt đầu rồi xong (như vuốt làm mới) ⇒ trạng thái D8 cuối lượt; `null` = quá lâu / lỗi đọc. */
    private suspend fun awaitRunEnd(): SyncStatus? =
        try {
            withTimeoutOrNull(START_TIMEOUT_MS) { getSyncStatus().first { it.isSyncing } }
            withTimeoutOrNull(FINISH_TIMEOUT_MS) { getSyncStatus().first { !it.isSyncing } }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null                                                   // không báo, lượt vẫn chạy nền
        }

    fun restore() {
        viewModelScope.launch {
            val online = runCatching { restoreFromServer() }.getOrElse { return@launch }
            _events.send(Event.RestoreQueued(online))
            if (online) awaitRunEnd()?.let { _events.send(Event.RestoreDone(it.lastError == null)) }
        }
    }

    private companion object {
        /** WorkManager thường bắt đầu trong vài giây; quá hạn ⇒ coi như lượt đã chạy xong rất nhanh. */
        const val START_TIMEOUT_MS = 10_000L
        const val FINISH_TIMEOUT_MS = 60_000L
    }
}
