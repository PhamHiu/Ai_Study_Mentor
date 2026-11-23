package com.aistudymentor.ui.profile

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.data.repository.sync.SyncStatus
import com.aistudymentor.databinding.FragmentSyncBinding
import com.aistudymentor.utils.DateUtils
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.showToast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint

/**
 * Màn Đồng bộ (mở từ dòng "Đồng bộ & ngoại tuyến" ở Hồ sơ): trạng thái (D8) · nút trái "Đồng bộ" = tải lên ·
 * nút phải "Khôi phục" = tải lại toàn bộ từ máy chủ (hỏi xác nhận vì có thể xóa bản chỉ có trên máy).
 * Cả hai chạy nền qua WorkManager (chưa có mạng ⇒ chạy khi có mạng); đang chạy thì khóa nút.
 */
@AndroidEntryPoint
class SyncFragment : Fragment(R.layout.fragment_sync) {

    private val viewModel: SyncViewModel by viewModels()
    private var _binding: FragmentSyncBinding? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentSyncBinding.bind(view).also { _binding = it }
        b.btnBack.setOnClickListener { findNavController().navigateUp() }
        b.btnPush.setOnClickListener { viewModel.push() }
        b.btnRestore.setOnClickListener { confirmRestore() }
        collectWhenStarted(viewModel.status) { render(it) }
        collectWhenStarted(viewModel.events) { event ->
            showToast(getString(when (event) {
                is SyncViewModel.Event.PushQueued -> if (event.online) R.string.sync_push_started else R.string.sync_push_queued
                is SyncViewModel.Event.RestoreQueued -> if (event.online) R.string.sync_restore_started else R.string.sync_restore_queued
                is SyncViewModel.Event.PushDone -> if (event.success) R.string.sync_push_done else R.string.sync_push_failed
                is SyncViewModel.Event.RestoreDone -> if (event.success) R.string.sync_restore_done else R.string.sync_restore_failed
            }))
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun render(status: SyncStatus?) {
        val b = _binding ?: return
        val running = status?.isSyncing == true
        b.progress.isVisible = running
        b.btnPush.isEnabled = status != null && !running
        b.btnRestore.isEnabled = status != null && !running
        if (status == null) { b.tvStatus.text = ""; b.tvDetail.isVisible = false; return }
        val t = SyncStatusFormat.of(status)
        b.tvStatus.text = getString(t.valueRes, *t.valueArgs.toTypedArray())
        val detail = listOfNotNull(
            t.errorRes?.let { getString(it) },
            t.lastSyncAt?.let { getString(R.string.pf_sync_last, DateUtils.formatVn(it)) },
            if (t.showRetry) getString(R.string.pf_sync_retry_hint) else null
        ).joinToString(" · ")
        b.tvDetail.text = detail
        b.tvDetail.isVisible = detail.isNotEmpty()
    }

    private fun confirmRestore() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.sync_restore_confirm_title)
            .setMessage(R.string.sync_restore_confirm_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.sync_restore) { _, _ -> viewModel.restore() }
            .show()
    }
}
