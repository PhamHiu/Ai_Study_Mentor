package com.aistudymentor.ui.history

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentConversationReviewBinding
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import com.aistudymentor.utils.showToast
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class ConversationReviewFragment : Fragment(R.layout.fragment_conversation_review) {
    private val viewModel: ConversationReviewViewModel by viewModels()
    private val reviewTime: com.aistudymentor.ui.progress.AnswerReviewViewModel by viewModels()
    private var _binding: FragmentConversationReviewBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentConversationReviewBinding.bind(view)
        view.applyHistoryBottomInset()
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        val adapter = HistoryMessageAdapter(createHistoryMarkwon(), viewModel::toggle,
            attachmentScope = viewLifecycleOwner.lifecycleScope,
            readAttachment = viewModel::readAttachment,
            openAttachment = { uid -> HistoryAttachmentDialog.open(childFragmentManager, uid) })
        binding.rvMessages.layoutManager = LinearLayoutManager(requireContext())
        binding.rvMessages.adapter = adapter
        reviewTime.open(arguments?.getLong(com.aistudymentor.utils.AppConstants.NavArgs.CONVERSATION_LOCAL_ID) ?: 0L)
        com.aistudymentor.ui.progress.AnswerReviewObserver(this, reviewTime, view,
            binding.rvMessages, binding.rvMessages, adapter, intArrayOf(R.id.tvContent))
        collectWhenStarted(reviewTime.saveFailed) { failed ->
            if (failed) showToast(getString(R.string.d_review_time_save_error))
        }
        binding.btnReview.setOnClickListener { viewModel.review() }
        collectWhenStarted(viewModel.uiState) { state ->
            renderState(state, binding.rvMessages, binding.stateLoading, binding.stateEmpty, binding.stateError,
                emptyMessage = getString(R.string.history_missing_conversation), onRetry = viewModel::retry)
            val content = (state as? UiState.Success)?.data
            binding.reviewActions.isVisible = content?.messages?.any { it.sender == "ai" && it.content.isNotBlank() } == true
            if (content != null) {
                binding.toolbar.subtitle = content.conversation.title
                adapter.submitList(content.messages) {
                    _binding?.let { current ->
                        viewModel.consumeFocusMessage()?.let { uid ->
                            val position = adapter.currentList.indexOfFirst { it.uid == uid }
                            if (position >= 0) current.rvMessages.scrollToPosition(position)
                        }
                    }
                }
            }
        }
        collectWhenStarted(viewModel.pending) { adapter.updatePending(it) }
        collectWhenStarted(viewModel.reviewing) { busy ->
            binding.btnReview.isEnabled = !busy
            binding.btnReview.setText(if (busy) R.string.history_review_saving else R.string.history_review_complete)
        }
        collectWhenStarted(viewModel.earnedXp) { earned ->
            binding.tvReviewStatus.text = when {
                earned == null -> getString(R.string.history_review_note)
                earned > 0 -> getString(R.string.history_review_earned, earned)
                else -> getString(R.string.history_review_already_rewarded)
            }
        }
        collectWhenStarted(viewModel.message) { showToast(it) }
    }

    override fun onDestroyView() {
        binding.rvMessages.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
