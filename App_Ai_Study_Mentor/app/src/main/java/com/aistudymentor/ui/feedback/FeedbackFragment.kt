package com.aistudymentor.ui.feedback

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentFeedbackBinding
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.showToast
import dagger.hilt.android.AndroidEntryPoint

/**
 * [Bước 10 — Fragment] Màn Gửi phản hồi (F59; 06, Mục 10).
 *
 * Mẫu chung cho mọi Fragment:
 * - Chỉ hiển thị + chuyển thao tác cho ViewModel (luật A1), không chứa luật nghiệp vụ.
 * - ViewBinding: gán ở `onViewCreated`, trả `null` ở `onDestroyView` để tránh rò rỉ bộ nhớ.
 * - Theo dõi state bằng `collectWhenStarted` (tự dừng khi màn hình ẩn).
 */
@AndroidEntryPoint
class FeedbackFragment : Fragment(R.layout.fragment_feedback) {

    private val viewModel: FeedbackViewModel by viewModels()
    private var _binding: FragmentFeedbackBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentFeedbackBinding.bind(view)

        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.btnSend.setOnClickListener {
            viewModel.send(selectedCategory(), binding.edtContent.text?.toString().orEmpty())
        }

        collectWhenStarted(viewModel.uiState) { render(it) }
        collectWhenStarted(viewModel.message) { showToast(it) }
    }

    /** Vẽ màn hình theo state. */
    private fun render(state: UiState<Long>) {
        binding.progressBar.isVisible = state is UiState.Loading
        binding.btnSend.isEnabled = state !is UiState.Loading
        binding.tilContent.error = (state as? UiState.Error)?.message
        if (state is UiState.Success) findNavController().navigateUp()   // đã lưu ⇒ quay lại màn trước
    }

    /** Chip đang chọn ⇒ mã loại phản hồi gửi cho ViewModel. */
    private fun selectedCategory(): String = when (binding.chipGroupCategory.checkedChipId) {
        R.id.chipBug -> AppConstants.FeedbackCategory.BUG
        R.id.chipFeature -> AppConstants.FeedbackCategory.FEATURE
        R.id.chipAiAnswer -> AppConstants.FeedbackCategory.AI_ANSWER
        else -> AppConstants.FeedbackCategory.SUGGESTION
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
