package com.aistudymentor.ui.common

import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.aistudymentor.R
import com.aistudymentor.usecase.sync.GetSyncStatusUseCase
import com.aistudymentor.usecase.sync.RequestSyncUseCase
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.showToast
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Vuốt xuống để làm mới (11 Mục 2.5 "kéo làm mới"): hẹn 1 lượt đồng bộ đầy đủ (tải lên + tải về) rồi giữ vòng xoay tới khi lượt
 * xong. Dữ liệu trên màn đọc Room qua Flow ⇒ pull xong là màn tự cập nhật, không phải tải lại gì thêm.
 * ViewModel riêng theo phạm vi từng Fragment (Fragment lấy qua [installPullToRefresh] / [bindPullToRefresh]) ⇒ không phải sửa
 * ViewModel chính của các màn; vẫn chỉ gọi UseCase (luật A2).
 */
@HiltViewModel
class PullRefreshViewModel @Inject constructor(
    private val requestSync: RequestSyncUseCase,
    private val getSyncStatus: GetSyncStatusUseCase
) : ViewModel() {
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _offline = Channel<Unit>(Channel.CONFLATED)
    /** Phát khi người dùng vuốt lúc chưa có mạng (đã hẹn, chạy khi có mạng). */
    val offline: Flow<Unit> = _offline.receiveAsFlow()

    private val _done = Channel<Boolean>(Channel.CONFLATED)
    /** Lượt đã xong (tải dữ liệu về máy): `true` = không lỗi. Quá hạn chờ ⇒ không phát. */
    val done: Flow<Boolean> = _done.receiveAsFlow()

    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            try {
                // Đang có lượt chạy ⇒ chỉ chờ lượt đó xong, không hẹn thêm (tránh thay thế lượt đang chạy).
                val running = getSyncStatus().first().isSyncing
                if (!running && !requestSync()) { _offline.trySend(Unit); return@launch }
                withTimeoutOrNull(START_TIMEOUT_MS) { getSyncStatus().first { it.isSyncing } }
                withTimeoutOrNull(FINISH_TIMEOUT_MS) { getSyncStatus().first { !it.isSyncing } }
                    ?.let { _done.trySend(it.lastError == null) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Lỗi đọc trạng thái: chỉ tắt vòng xoay; lỗi đồng bộ (nếu có) hiện ở màn Đồng bộ.
            } finally {
                _refreshing.value = false
            }
        }
    }

    private companion object {
        /** WorkManager thường bắt đầu trong vài giây; quá hạn ⇒ coi như lượt đã chạy xong rất nhanh. */
        const val START_TIMEOUT_MS = 10_000L
        /** Không giữ vòng xoay mãi khi mạng chậm — lượt vẫn chạy tiếp ở nền. */
        const val FINISH_TIMEOUT_MS = 60_000L
    }
}

/**
 * Bọc [content] trong [SwipeRefreshLayout] ngay tại chỗ (giữ vị trí + LayoutParams trong cha) ⇒ không phải sửa layout XML.
 * [content] không được là gốc của Fragment (gốc dùng [bindPullToRefresh] với SwipeRefreshLayout khai báo sẵn trong XML).
 */
fun Fragment.installPullToRefresh(
    content: View,
    canScrollUp: () -> Boolean = { content.canScrollVertically(-1) }
): SwipeRefreshLayout {
    val parent = content.parent as ViewGroup
    val index = parent.indexOfChild(content)
    val params = content.layoutParams
    parent.removeViewAt(index)
    val swipe = SwipeRefreshLayout(content.context)
    swipe.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    parent.addView(swipe, index, params)
    bindPullToRefresh(swipe, canScrollUp)
    return swipe
}

/** Gắn [SwipeRefreshLayout] có sẵn: vuốt ⇒ đồng bộ · vòng xoay theo lượt · chưa có mạng ⇒ báo. */
fun Fragment.bindPullToRefresh(swipe: SwipeRefreshLayout, canScrollUp: (() -> Boolean)? = null) {
    val refresher = ViewModelProvider(this)[PullRefreshViewModel::class.java]
    swipe.setColorSchemeColors(ContextCompat.getColor(requireContext(), R.color.teal_strong))
    // Nội dung là danh sách lồng trong khung ⇒ hỏi đúng view đang cuộn, để vuốt xuống giữa danh sách vẫn là cuộn.
    canScrollUp?.let { check -> swipe.setOnChildScrollUpCallback { _, _ -> check() } }
    swipe.setOnRefreshListener { refresher.refresh() }
    collectWhenStarted(refresher.refreshing) { swipe.isRefreshing = it }
    collectWhenStarted(refresher.offline) { showToast(getString(R.string.refresh_offline)) }
    collectWhenStarted(refresher.done) { ok -> showToast(getString(if (ok) R.string.refresh_done else R.string.refresh_failed)) }
}
