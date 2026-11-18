package com.aistudymentor.ui.history

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.viewModels
import com.aistudymentor.R
import com.aistudymentor.databinding.DialogHistoryAttachmentBinding
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import dagger.hilt.android.AndroidEntryPoint

/** Cửa sổ riêng lấy focus: F31 ở Chat/Review dừng khi câu trả lời bị trình xem che. */
@AndroidEntryPoint
class HistoryAttachmentDialog : DialogFragment(R.layout.dialog_history_attachment) {
    private val viewModel: HistoryAttachmentViewModel by viewModels()
    private var binding: DialogHistoryAttachmentBinding? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, 0)
    }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val current = DialogHistoryAttachmentBinding.bind(view)
        binding = current
        ViewCompat.setOnApplyWindowInsetsListener(view) { target, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            target.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(view)
        current.btnClose.setOnClickListener { dismiss() }
        current.btnRetry.setOnClickListener { viewModel.retry() }
        current.btnPrevious.setOnClickListener { viewModel.move(-1) }
        current.btnNext.setOnClickListener { viewModel.move(1) }
        current.btnZoomIn.setOnClickListener { current.ivPage.zoomBy(1.5f) }
        current.btnZoomOut.setOnClickListener { current.ivPage.zoomBy(1f / 1.5f) }
        current.btnFit.setOnClickListener { current.ivPage.resetZoom() }
        collectWhenStarted(viewModel.state) { state ->
            val page = (state as? UiState.Success)?.data
            current.loadingPanel.isVisible = state is UiState.Loading
            current.errorPanel.isVisible = state is UiState.Error
            current.tvError.text = (state as? UiState.Error)?.message.orEmpty()
            current.controls.isVisible = page != null
            current.ivPage.isVisible = page != null
            current.ivPage.show(page?.bitmap)
            if (page != null) {
                current.tvFileName.text = page.displayName
                current.ivPage.contentDescription = page.displayName
                current.pdfControls.isVisible = page.mimeType == "application/pdf"
                current.tvPage.text = getString(R.string.d_attachment_page, page.pageIndex + 1, page.pageCount)
                current.btnPrevious.isEnabled = page.pageIndex > 0
                current.btnNext.isEnabled = page.pageIndex + 1 < page.pageCount
            }
        }
    }
    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }
    override fun onDestroyView() {
        binding?.ivPage?.show(null)
        binding = null
        super.onDestroyView()
    }
    companion object {
        private const val TAG = "history_attachment"
        fun open(manager: FragmentManager, messageUid: String) {
            if (manager.isStateSaved || manager.findFragmentByTag(TAG) != null) return
            HistoryAttachmentDialog().apply {
                arguments = bundleOf("attachment_message_uid" to messageUid)
            }.showNow(manager, TAG)
        }
    }
}
