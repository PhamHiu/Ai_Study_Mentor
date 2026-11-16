package com.aistudymentor.ui.game

import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentGameListBinding
import com.aistudymentor.usecase.game.GameCard
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.GameMode
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import com.aistudymentor.utils.showToast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint

/**
 * [Bước 10 — Fragment] Tab Game: thư viện game + nút tạo game (F21, F22; prototype "Danh sách game"). Chủ: C.
 * Game nằm sẵn trong Room ⇒ chơi được cả khi offline.
 */
@AndroidEntryPoint
class GameListFragment : Fragment(R.layout.fragment_game_list) {

    private val viewModel: GameListViewModel by viewModels()
    private var _binding: FragmentGameListBinding? = null
    private val binding get() = _binding!!

    private val adapter = GameAdapter(onClick = { viewModel.open(it) }, onDelete = { confirmDelete(it) })
    private var suggestionHandled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        suggestionHandled = savedInstanceState?.getBoolean("game_suggestion_handled") ?: false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("game_suggestion_handled", suggestionHandled)
        super.onSaveInstanceState(outState)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentGameListBinding.bind(view)

        binding.rvGames.adapter = adapter
        binding.btnCreate.setOnClickListener { openCreateDialog() }
        binding.cardCreate.setOnClickListener { openCreateDialog() }
        binding.chipGroupFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            viewModel.setFilter(
                when (checkedIds.firstOrNull()) {
                    R.id.chipStandard -> GameMode.STANDARD
                    R.id.chipExam -> GameMode.EXAM
                    R.id.chipPractice -> GameMode.PRACTICE
                    else -> null
                }
            )
        }

        collectWhenStarted(viewModel.uiState) { state ->
            renderState(
                state, binding.rvGames, binding.stateLoading, binding.stateEmpty, binding.stateError,
                emptyMessage = getString(if (viewModel.isFiltered) R.string.game_empty_filter else R.string.game_empty)
            )
            if (state is UiState.Success) adapter.submitList(state.data)
        }
        collectWhenStarted(viewModel.message) { showToast(it) }
        // D → C: chỉ điền gợi ý vào form, không tự gọi AI tạo game.
        val suggestedTopic = arguments?.getString(AppConstants.NavArgs.SUGGESTED_GAME_TOPIC).orEmpty()
        if (!suggestionHandled && suggestedTopic.isNotBlank()) {
            suggestionHandled = true
            openCreateDialog(suggestedTopic)
        }
        collectWhenStarted(viewModel.navigation) { nav ->
            when (nav) {
                is GameNav.Stages -> findNavController().navigate(
                    R.id.stageListFragment, bundleOf(AppConstants.NavArgs.GAME_ID to nav.gameLocalId)
                )
                is GameNav.Quiz -> findNavController().navigate(
                    R.id.quizPlayFragment, bundleOf(AppConstants.NavArgs.QUIZ_ID to nav.quizLocalId)
                )
            }
        }
    }

    /** Xóa không hoàn tác được ⇒ hỏi lại trước khi xóa. */
    private fun confirmDelete(game: GameCard) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.game_delete_title)
            .setMessage(getString(R.string.game_delete_message, game.topic.orEmpty()))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.game_delete) { _, _ -> viewModel.delete(game) }
            .show()
    }

    private fun openCreateDialog(suggestedTopic: String? = null) {
        if (childFragmentManager.findFragmentByTag(CreateGameDialog.TAG) != null) return
        viewModel.startCreate()
        CreateGameDialog().apply {
            arguments = Bundle().apply { putString(AppConstants.NavArgs.SUGGESTED_GAME_TOPIC, suggestedTopic) }
        }.show(childFragmentManager, CreateGameDialog.TAG)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.rvGames.adapter = null
        _binding = null
    }
}
