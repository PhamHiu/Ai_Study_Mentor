package com.aistudymentor.utils

import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.aistudymentor.databinding.ViewStateEmptyBinding
import com.aistudymentor.databinding.ViewStateErrorBinding
import com.aistudymentor.databinding.ViewStateLoadingBinding
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Fragment theo dõi Flow bằng 1 dòng, tự dừng khi màn hình ẩn — 06, Mục 11.6 */
fun <T> Fragment.collectWhenStarted(flow: Flow<T>, action: suspend (T) -> Unit) {
    viewLifecycleOwner.lifecycleScope.launch {
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            flow.collect { action(it) }
        }
    }
}

/** Hiện Toast ngắn — dùng cho luồng `message` của ViewModel. */
fun Fragment.showToast(message: String) =
    Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()

/**
 * Bật / tắt view theo [UiState] để MỌI màn hình hiển thị loading / empty / error giống nhau
 * (06, Mục 2.4 — Definition of Done: mỗi màn hình có đủ 3 trạng thái).
 *
 * | state      | Hiện                                   |
 * |------------|----------------------------------------|
 * | Idle       | [content] (vd form chưa gửi)           |
 * | Loading    | [loading]                              |
 * | Success    | [content]                              |
 * | Empty      | [empty] (+ [emptyMessage] nếu có)      |
 * | Error      | [error] + message; nút Thử lại nếu có [onRetry] |
 *
 * Cách dùng:
 * 1. Layout màn hình include 3 view trạng thái:
 * ```xml
 * <include android:id="@+id/stateLoading" layout="@layout/view_state_loading" />
 * <include android:id="@+id/stateEmpty" layout="@layout/view_state_empty" />
 * <include android:id="@+id/stateError" layout="@layout/view_state_error" />
 * ```
 * 2. Fragment:
 * ```
 * collectWhenStarted(viewModel.uiState) { state ->
 *     renderState(state, binding.rvItems, binding.stateLoading, binding.stateEmpty, binding.stateError,
 *         onRetry = viewModel::reload)
 *     if (state is UiState.Success) adapter.submitList(state.data)
 * }
 * ```
 */
fun renderState(
    state: UiState<*>,
    content: View,
    loading: ViewStateLoadingBinding,
    empty: ViewStateEmptyBinding,
    error: ViewStateErrorBinding,
    emptyMessage: String? = null,
    onRetry: (() -> Unit)? = null
) {
    content.isVisible = state is UiState.Idle || state is UiState.Success
    loading.root.isVisible = state is UiState.Loading
    empty.root.isVisible = state is UiState.Empty
    error.root.isVisible = state is UiState.Error

    if (state is UiState.Empty && emptyMessage != null) empty.tvEmpty.text = emptyMessage
    if (state is UiState.Error) {
        error.tvError.text = state.message
        error.btnRetry.isVisible = onRetry != null
        error.btnRetry.setOnClickListener { onRetry?.invoke() }
    }
}
