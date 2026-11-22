package com.aistudymentor.ui.game

import android.animation.ValueAnimator
import com.aistudymentor.ui.common.installPullToRefresh
import android.os.Bundle
import android.view.View
import android.view.animation.LinearInterpolator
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
import kotlin.math.PI
import kotlin.math.sin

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
    private var createAnimators: List<ValueAnimator> = emptyList()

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
        installPullToRefresh(binding.rvGames.parent as View) { binding.rvGames.isShown && binding.rvGames.canScrollVertically(-1) }

        binding.rvGames.adapter = adapter
        binding.cardCreate.setOnClickListener { openCreateDialog() }
        startCreateAnimation()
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

    /**
     * Hoạt ảnh banner Tạo trò chơi:
     * - 2 bàn tay chú bò thay nhau bấm tay cầm ([TAPS] nhịp rồi nghỉ, lặp mỗi [HAND_LOOP_MS]);
     * - nút "Tạo ngay" nhún nhẹ 2 nhịp rồi nghỉ (lặp mỗi [BUTTON_LOOP_MS]) — gọi chú ý nhưng không rối mắt.
     * Lớp chỉ phóng to + nhấn xuống (không thu nhỏ) để luôn che kín hình gốc phía sau.
     * Tắt hoạt ảnh trong cài đặt máy (animator scale = 0) ⇒ đứng yên.
     */
    private fun startCreateAnimation() {
        val press = 1.2f * resources.displayMetrics.density
        val hands = listOf(binding.imgCowHandLeft, binding.imgCowHandRight)
        val handLoop = loop(HAND_LOOP_MS) { t ->
            val tap = (t / TAP_MS).toInt()
            hands.forEachIndexed { index, hand ->
                val e = if (tap < TAPS && tap % 2 == index) bump(t - tap * TAP_MS, TAP_MS) else 0f
                hand.scaleX = 1f + 0.12f * e
                hand.scaleY = hand.scaleX
                hand.translationY = press * e
            }
        }
        val buttonLoop = loop(BUTTON_LOOP_MS) { t ->
            val pulse = (t / PULSE_MS).toInt()
            val e = if (pulse < 2) bump(t - pulse * PULSE_MS, PULSE_MS) else 0f
            binding.imgCreateButton.scaleX = 1f + 0.045f * e
            binding.imgCreateButton.scaleY = binding.imgCreateButton.scaleX
        }
        createAnimators = listOf(handLoop, buttonLoop).onEach { it.start() }
    }

    /** Vòng lặp vô hạn chạy đều theo thời gian (ms) trong chu kỳ [periodMs]. */
    private fun loop(periodMs: Float, onFrame: (Float) -> Unit) = ValueAnimator.ofFloat(0f, periodMs).apply {
        duration = periodMs.toLong()
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { onFrame(it.animatedValue as Float) }
    }

    /** Nhịp 0 → 1 → 0 trong [lengthMs]. */
    private fun bump(elapsedMs: Float, lengthMs: Float) = sin(PI * elapsedMs / lengthMs).toFloat()

    override fun onDestroyView() {
        super.onDestroyView()
        createAnimators.forEach { it.cancel() }
        createAnimators = emptyList()
        binding.rvGames.adapter = null
        _binding = null
    }

    private companion object {
        const val HAND_LOOP_MS = 1500f   // 4 nhịp bấm (~0,7 s) rồi nghỉ
        const val TAP_MS = 170f
        const val TAPS = 4
        const val BUTTON_LOOP_MS = 2400f // 2 nhịp nhún (~0,56 s) rồi nghỉ
        const val PULSE_MS = 280f
    }
}
