package com.aistudymentor.ui.history

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentHistoryBinding
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import com.google.android.material.chip.Chip
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class HistoryFragment : Fragment(R.layout.fragment_history) {
    private val viewModel: HistoryViewModel by viewModels()
    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentHistoryBinding.bind(view)
        val adapter = HistoryAdapter { openHistoryConversation(it.localId) }
        binding.rvHistory.layoutManager = LinearLayoutManager(requireContext())
        binding.rvHistory.adapter = adapter
        binding.btnBookmarks.setOnClickListener { findNavController().navigate(R.id.bookmarkFragment) }

        binding.edtSearch.setText(viewModel.query.value)
        binding.edtSearch.doAfterTextChanged { viewModel.setQuery(it?.toString().orEmpty()) }
        binding.edtSearch.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) {
                WindowInsetsControllerCompat(requireActivity().window, view).hide(WindowInsetsCompat.Type.ime())
                binding.edtSearch.clearFocus()
                true
            } else false
        }
        val subjects = listOf<String?>(null) + AppConstants.Subject.ALL
        val labels = subjects.map { if (it == null) getString(R.string.history_all_subjects) else requireContext().historySubjectLabel(it) }
        binding.spinnerSubject.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, labels)
        binding.spinnerSubject.setSelection(subjects.indexOf(viewModel.subject.value).coerceAtLeast(0))
        binding.spinnerSubject.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, row: View?, position: Int, id: Long) {
                viewModel.setSubject(subjects[position])
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        collectWhenStarted(viewModel.uiState) { state ->
            val emptyText = if (viewModel.query.value.isNotBlank() || viewModel.subject.value != null)
                R.string.history_no_results else R.string.history_empty
            renderState(state, binding.rvHistory, binding.stateLoading, binding.stateEmpty, binding.stateError,
                emptyMessage = getString(emptyText), onRetry = viewModel::retry)
            if (state is UiState.Success) adapter.submitList(state.data)
        }
        collectWhenStarted(viewModel.topics) { topics ->
            binding.topicsSection.isVisible = topics.isNotEmpty()
            binding.chipTopics.removeAllViews()
            topics.forEach { topic ->
                val chip = Chip(requireContext()).apply {
                    text = topic.title?.takeIf { it.isNotBlank() } ?: getString(R.string.history_title_fallback)
                    isCheckable = false
                    maxWidth = (220 * resources.displayMetrics.density).toInt()
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setOnClickListener { openHistoryConversation(topic.localId) }
                }
                binding.chipTopics.addView(chip)
            }
        }
    }

    override fun onDestroyView() {
        binding.rvHistory.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
