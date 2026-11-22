package com.aistudymentor.ui.history

import android.content.res.ColorStateList
import com.aistudymentor.ui.common.installPullToRefresh
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.PopupMenu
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
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.databinding.FragmentHistoryBinding
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import com.aistudymentor.utils.showToast
import com.google.android.material.chip.Chip
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.combine

@AndroidEntryPoint
class HistoryFragment : Fragment(R.layout.fragment_history) {
    private val viewModel: HistoryViewModel by viewModels()
    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!
    private var renderedFilters: Pair<List<String?>, String?>? = null
    private var scrollTopAfterSave = false

    private companion object {
        const val MENU_CHATS = 1
        const val MENU_QUESTIONS = 2
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentHistoryBinding.bind(view)
        // Vuốt xuống ⇒ đồng bộ; khung chứa 3 danh sách (theo bộ lọc) + trạng thái trống — hỏi danh sách đang hiện đã ở đầu chưa.
        installPullToRefresh(binding.listCard.parent as View) {
            listOf(binding.rvHistory, binding.rvSubjects, binding.rvSaved).any { it.isShown && it.canScrollVertically(-1) }
        }
        val adapter = HistoryAdapter(onBookmark = {
            scrollTopAfterSave = true
            viewModel.toggleConversationSaved(it.localId)
        }) { item ->
            findNavController().navigate(R.id.chatFragment, Bundle().apply {
                putLong(AppConstants.NavArgs.CONVERSATION_LOCAL_ID, item.localId)
            })
        }
        val subjectAdapter = HistorySubjectAdapter(viewModel::openSubject)
        binding.rvHistory.layoutManager = LinearLayoutManager(requireContext())
        binding.rvHistory.adapter = adapter
        binding.rvSubjects.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.rvSubjects.adapter = subjectAdapter
        val savedAdapter = HistoryMessageAdapter(createHistoryMarkwon(), viewModel::toggleSaved, open = {
            openHistoryConversation(it.conversationLocalId, it.uid)
        })
        binding.rvSaved.layoutManager = LinearLayoutManager(requireContext())
        binding.rvSaved.adapter = savedAdapter
        binding.btnSearchMode.setOnClickListener(::showSearchModeMenu)
        binding.edtSearch.setText(viewModel.query.value)
        placeSearchMode(viewModel.query.value.isNotEmpty())
        binding.edtSearch.doAfterTextChanged {
            viewModel.setQuery(it?.toString().orEmpty())
            placeSearchMode(!it.isNullOrEmpty())
        }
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

        collectWhenStarted(combine(viewModel.mode, viewModel.uiState, viewModel.savedAnswers, ::Triple)) { (mode, state, saved) ->
            (state as? UiState.Success)?.let {
                binding.tvLibraryCount.text = getString(R.string.history_library_count, it.data.totalCount)
            }
            renderMode(mode)
            if (mode == HistorySearchMode.QUESTIONS) renderSaved(saved, savedAdapter)
            else renderChats(state, adapter, subjectAdapter)
        }
        collectWhenStarted(viewModel.conversations) { savedAdapter.updateConversations(it) }
        collectWhenStarted(viewModel.reviewStatus) { savedAdapter.updateReviewStatus(it) }
        collectWhenStarted(viewModel.pending) { savedAdapter.updatePending(it) }
        collectWhenStarted(viewModel.message) { showToast(it) }
    }

    /** Ô bộ lọc nằm trong thanh tìm kiếm: có chữ ⇒ nút xóa (✕) hiện ở mép phải ⇒ dời ô bộ lọc sang trái nút đó. */
    private fun placeSearchMode(hasText: Boolean) {
        val params = binding.btnSearchMode.layoutParams as ViewGroup.MarginLayoutParams
        val end = ((if (hasText) 48 else 8) * resources.displayMetrics.density).toInt()
        if (params.marginEnd != end) {
            params.marginEnd = end
            binding.btnSearchMode.layoutParams = params
        }
    }

    /** Ô chọn bộ lọc trong thanh tìm kiếm: Đoạn chat (mặc định) / Câu hỏi. */
    private fun showSearchModeMenu(anchor: View) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, MENU_CHATS, 0, R.string.history_search_mode_chats)
            menu.add(0, MENU_QUESTIONS, 1, R.string.history_search_mode_questions)
            setOnMenuItemClickListener { item ->
                viewModel.setMode(if (item.itemId == MENU_QUESTIONS) HistorySearchMode.QUESTIONS else HistorySearchMode.CHATS)
                true
            }
            show()
        }
    }

    /** Đổi nhãn ô chọn + hint; chế độ Câu hỏi ẩn tab / chip môn (chỉ dành cho đoạn chat). */
    private fun renderMode(mode: HistorySearchMode) {
        val questions = mode == HistorySearchMode.QUESTIONS
        binding.btnSearchMode.setText(if (questions) R.string.history_search_mode_questions else R.string.history_search_mode_chats)
        binding.edtSearch.setHint(if (questions) R.string.history_search_hint_questions else R.string.history_search_hint)
        binding.historyTabs.isVisible = !questions
        if (questions) {
            binding.subjectFilters.isVisible = false
            binding.listCard.isVisible = false
            binding.rvSubjects.isVisible = false
        } else {
            binding.rvSaved.isVisible = false
        }
    }

    private fun renderSaved(state: UiState<List<MessageEntity>>, savedAdapter: HistoryMessageAdapter) {
        val emptyMessage = if (viewModel.query.value.isNotBlank()) R.string.history_empty_questions_search
            else R.string.history_empty_bookmarks
        renderState(state, binding.rvSaved, binding.stateLoading, binding.stateEmpty, binding.stateError,
            emptyMessage = getString(emptyMessage), onRetry = viewModel::retry)
        savedAdapter.submitList((state as? UiState.Success)?.data.orEmpty())
    }

    private fun renderChats(state: UiState<HistoryScreen>, adapter: HistoryAdapter, subjectAdapter: HistorySubjectAdapter) {
        if (state is UiState.Success) {
            val ui = state.data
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
            // Lưu / bỏ lưu đổi thời gian cập nhật ⇒ hội thoại chuyển lên đầu; RecyclerView giữ vị trí cuộn nên mục đó
            // khuất phía trên ⇒ khi thứ tự đổi ngay sau lúc bấm bookmark thì cuộn lên đầu để thấy hội thoại vừa bấm.
            val orderBefore = adapter.currentList.map { it.uid }
            adapter.submitList(ui.rows) {
                if (scrollTopAfterSave && orderBefore != ui.rows.map { it.uid }) {
                    scrollTopAfterSave = false
                    _binding?.rvHistory?.scrollToPosition(0)
                }
            }
            subjectAdapter.submitList(ui.visibleSubjects)
        } else {
            binding.rvSubjects.isVisible = false
            renderState(state, binding.listCard, binding.stateLoading, binding.stateEmpty,
                binding.stateError, onRetry = viewModel::retry)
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
        binding.rvSaved.adapter = null
        binding.rvSubjects.adapter = null
        renderedFilters = null
        _binding = null
        super.onDestroyView()
    }
}
