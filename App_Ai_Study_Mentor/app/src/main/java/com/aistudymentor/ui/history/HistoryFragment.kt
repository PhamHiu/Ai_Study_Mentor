package com.aistudymentor.ui.history

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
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
    private var renderedFilters: Pair<List<String?>, String?>? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentHistoryBinding.bind(view)
        val adapter = HistoryAdapter { item ->
            findNavController().navigate(R.id.chatFragment, Bundle().apply {
                putLong(AppConstants.NavArgs.CONVERSATION_LOCAL_ID, item.localId)
            })
        }
        val subjectAdapter = HistorySubjectAdapter(viewModel::openSubject)
        binding.rvHistory.layoutManager = LinearLayoutManager(requireContext())
        binding.rvHistory.adapter = adapter
        binding.rvSubjects.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.rvSubjects.adapter = subjectAdapter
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
        binding.historyTabs.setOnCheckedChangeListener { _, id ->
            viewModel.setTab(when (id) {
                R.id.tabBookmarks -> HistoryTab.BOOKMARKS
                R.id.tabSubjects -> HistoryTab.SUBJECTS
                else -> HistoryTab.ALL
            })
        }

        collectWhenStarted(viewModel.uiState) { state ->
            if (state is UiState.Success) {
                val ui = state.data
                binding.tvLibraryCount.text = getString(R.string.history_library_count, ui.totalCount)
                binding.historyTabs.check(when (ui.tab) {
                    HistoryTab.ALL -> R.id.tabAll
                    HistoryTab.BOOKMARKS -> R.id.tabBookmarks
                    HistoryTab.SUBJECTS -> R.id.tabSubjects
                })
                val grid = ui.tab == HistoryTab.SUBJECTS
                val filtersWereHidden = !binding.subjectFilters.isVisible
                binding.subjectFilters.isVisible = !grid
                renderFilters(ui)
                if (!grid && filtersWereHidden) {
                    (0 until binding.chipSubjects.childCount).map { binding.chipSubjects.getChildAt(it) as Chip }
                        .firstOrNull { it.isChecked }?.let(::revealSelectedChip)
                }
                val empty = if (grid) ui.visibleSubjects.isEmpty() else ui.rows.isEmpty()
                val message = when {
                    viewModel.query.value.isNotBlank() || (!grid && ui.selectedSubject != null) -> R.string.history_no_results
                    ui.tab == HistoryTab.BOOKMARKS -> R.string.history_empty_bookmarks
                    else -> R.string.history_empty
                }
                val content = if (grid) binding.rvSubjects else binding.listCard
                binding.rvSubjects.isVisible = grid
                binding.listCard.isVisible = !grid
                renderState(if (empty) UiState.Empty else state, content,
                    binding.stateLoading, binding.stateEmpty, binding.stateError,
                    emptyMessage = getString(message), onRetry = viewModel::retry)
                adapter.submitList(ui.rows)
                subjectAdapter.submitList(ui.visibleSubjects)
            } else {
                binding.rvSubjects.isVisible = false
                renderState(state, binding.listCard, binding.stateLoading, binding.stateEmpty,
                    binding.stateError, onRetry = viewModel::retry)
            }
        }
    }

    private fun renderFilters(ui: HistoryScreen) {
        val keys = (listOf<String?>(null) + ui.subjects.map { it.key } +
            listOfNotNull(ui.selectedSubject)).distinct()
        val filters = keys to ui.selectedSubject
        if (renderedFilters == filters) return
        if (renderedFilters?.first == keys) {
            keys.forEachIndexed { index, key ->
                val chip = binding.chipSubjects.getChildAt(index) as Chip
                chip.isChecked = key == ui.selectedSubject
                if (chip.isChecked) revealSelectedChip(chip)
            }
            renderedFilters = filters
            return
        }
        renderedFilters = filters
        binding.chipSubjects.removeAllViews()
        fun colors(selected: Int, normal: Int) = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), selected),
                com.aistudymentor.utils.ThemeColors.getColor(requireContext(), normal)))
        keys.forEach { key ->
            val chip = Chip(requireContext()).apply {
                id = View.generateViewId()
                text = if (key == null) getString(R.string.history_tab_all) else requireContext().historySubjectLabel(key)
                isCheckable = true
                isCheckedIconVisible = false
                setTextAppearance(R.style.TextAppearance_PartD_Filter)
                chipMinHeight = 36 * resources.displayMetrics.density
                shapeAppearanceModel = shapeAppearanceModel.toBuilder().setAllCornerSizes(999f).build()
                isChecked = key == ui.selectedSubject
                maxWidth = (220 * resources.displayMetrics.density).toInt()
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                chipBackgroundColor = colors(R.color.teal_soft, R.color.surface)
                chipStrokeColor = colors(R.color.teal, R.color.line)
                chipStrokeWidth = resources.displayMetrics.density
                setTextColor(colors(R.color.teal_strong, R.color.ink_2))
                setOnClickListener { viewModel.setSubject(key) }
            }
            binding.chipSubjects.addView(chip)
            if (chip.isChecked) revealSelectedChip(chip)
        }
    }

    /** Chọn môn từ lưới vẫn nhìn thấy chip đang chọn, kể cả chip nằm cuối dải ngang. */
    private fun revealSelectedChip(chip: Chip) {
        val views = binding
        chip.post {
            if (_binding !== views || !chip.isChecked || !views.subjectFilters.isVisible) return@post
            val scroll = views.subjectFilters
            val inset = (18 * resources.displayMetrics.density).toInt()
            val target = when {
                chip.left < scroll.scrollX + inset -> chip.left - inset
                chip.right > scroll.scrollX + scroll.width - inset -> chip.right - scroll.width + inset
                else -> scroll.scrollX
            }
            scroll.smoothScrollTo(target.coerceAtLeast(0), 0)
        }
    }

    override fun onDestroyView() {
        binding.rvHistory.adapter = null
        binding.rvSubjects.adapter = null
        renderedFilters = null
        _binding = null
        super.onDestroyView()
    }
}
