package com.aistudymentor.ui.game

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.GridLayoutManager
import com.aistudymentor.R
import com.aistudymentor.databinding.DialogExamNavBinding
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import dagger.hilt.android.AndroidEntryPoint

/**
 * Popup bảng số câu của Exam — mở bằng thanh "Đã làm x/y · Câu n/y" ở [QuizPlayFragment]. Chủ: C.
 * Dùng chung [QuizPlayViewModel] với màn làm bài. Bấm 1 số ⇒ [QuizPlayFragment.jumpTo] (lưu câu đang gõ rồi chuyển câu) ⇒ đóng popup.
 */
@AndroidEntryPoint
class ExamNavSheet : BottomSheetDialogFragment() {

    private val viewModel: QuizPlayViewModel by viewModels(ownerProducer = { requireParentFragment() })
    private var _binding: DialogExamNavBinding? = null
    private val binding get() = _binding!!

    private val navAdapter = ExamNavAdapter { index ->
        (parentFragment as? QuizPlayFragment)?.jumpTo(index)
        dismiss()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = DialogExamNavBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
        }
        binding.btnClose.setOnClickListener { dismiss() }
        binding.rvExamNav.layoutManager = GridLayoutManager(requireContext(), COLUMNS)
        binding.rvExamNav.adapter = navAdapter

        collectWhenStarted(viewModel.uiState) { state ->
            val ui = (state as? UiState.Success)?.data ?: return@collectWhenStarted
            binding.tvProgress.text = getString(R.string.quiz_exam_progress, ui.answeredCount, ui.questions.size)
            navAdapter.submitList(ui.questions.mapIndexed { i, q ->
                ExamNavCell(i + 1, ui.isAnswered(q), i == ui.index, q.localId in ui.flagged)
            })
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.rvExamNav.adapter = null
        _binding = null
    }

    companion object {
        const val TAG = "ExamNavSheet"
        private const val COLUMNS = 6
    }
}
