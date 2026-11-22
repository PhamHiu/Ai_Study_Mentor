package com.aistudymentor.ui.history

import android.os.Bundle
import com.aistudymentor.ui.common.installPullToRefresh
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentBookmarkBinding
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import com.aistudymentor.utils.showToast
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class BookmarkFragment : Fragment(R.layout.fragment_bookmark) {
    private val viewModel: BookmarkViewModel by viewModels()
    private var _binding: FragmentBookmarkBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentBookmarkBinding.bind(view)
        installPullToRefresh(binding.rvMessages.parent as View) { binding.rvMessages.isShown && binding.rvMessages.canScrollVertically(-1) }
        view.applyHistoryBottomInset()
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        val adapter = HistoryMessageAdapter(createHistoryMarkwon(), viewModel::toggle, open = {
            openHistoryConversation(it.conversationLocalId, it.uid)
        })
        binding.rvMessages.layoutManager = LinearLayoutManager(requireContext())
        binding.rvMessages.adapter = adapter
        collectWhenStarted(viewModel.uiState) { state ->
            renderState(state, binding.rvMessages, binding.stateLoading, binding.stateEmpty, binding.stateError,
                emptyMessage = getString(R.string.history_empty_bookmarks), onRetry = viewModel::retry)
            if (state is UiState.Success) {
                adapter.submitList(state.data)
                binding.toolbar.subtitle = getString(R.string.d_bookmark_count, state.data.size)
            } else if (state is UiState.Empty) {
                adapter.submitList(emptyList())
                binding.toolbar.subtitle = getString(R.string.d_bookmark_count, 0)
            }
        }
        collectWhenStarted(viewModel.conversations) { adapter.updateConversations(it) }
        collectWhenStarted(viewModel.reviewStatus) { adapter.updateReviewStatus(it) }
        collectWhenStarted(viewModel.pending) { adapter.updatePending(it) }
        collectWhenStarted(viewModel.message) { showToast(it) }
    }

    override fun onDestroyView() {
        binding.rvMessages.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
