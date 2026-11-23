package com.aistudymentor.ui.feedback

import android.os.Bundle
import android.view.View
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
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
 *
 * Ảnh minh họa: chọn nhiều ảnh bằng Photo Picker (không cần quyền), xem trước dạng ô vuông; tạm chưa gửi.
 */
@AndroidEntryPoint
class FeedbackFragment : Fragment(R.layout.fragment_feedback) {

    private val viewModel: FeedbackViewModel by viewModels()
    private var _binding: FragmentFeedbackBinding? = null
    private val binding get() = _binding!!

    private val pickImages = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(AppConstants.Feedback.MAX_IMAGES)
    ) { uris -> viewModel.addImages(uris.map { it.toString() }) }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentFeedbackBinding.bind(view)

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnSend.setOnClickListener {
            viewModel.send(
                selectedCategory(),
                binding.edtTitle.text?.toString().orEmpty(),
                binding.edtContent.text?.toString().orEmpty()
            )
        }
        // Gõ lại ⇒ xóa lỗi của ô đó
        binding.edtTitle.doAfterTextChanged { binding.tilTitle.error = null }
        binding.edtContent.doAfterTextChanged { binding.tilContent.error = null }

        val adapter = FeedbackImageAdapter(
            spanCount = IMAGE_COLUMNS,
            onAdd = { pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onRemove = viewModel::removeImage
        )
        binding.rvImages.layoutManager = GridLayoutManager(requireContext(), IMAGE_COLUMNS)
        binding.rvImages.adapter = adapter

        collectWhenStarted(viewModel.uiState) { render(it) }
        collectWhenStarted(viewModel.fieldError) { error ->
            binding.tilTitle.error = error?.takeIf { it.field == FeedbackViewModel.Field.TITLE }?.message
            binding.tilContent.error = error?.takeIf { it.field == FeedbackViewModel.Field.CONTENT }?.message
        }
        collectWhenStarted(viewModel.images) { adapter.submit(it) }
        collectWhenStarted(viewModel.message) { showToast(it) }
    }

    /** Vẽ màn hình theo state. */
    private fun render(state: UiState<Long>) {
        binding.progressBar.isVisible = state is UiState.Loading
        binding.btnSend.isEnabled = state !is UiState.Loading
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

    private companion object {
        const val IMAGE_COLUMNS = 4
    }
}
