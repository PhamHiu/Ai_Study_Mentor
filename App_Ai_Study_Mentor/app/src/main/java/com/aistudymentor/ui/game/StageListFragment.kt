package com.aistudymentor.ui.game

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentStageListBinding
import com.aistudymentor.databinding.ItemStageBinding
import com.aistudymentor.usecase.game.GameCard
import com.aistudymentor.usecase.game.StageCard
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import dagger.hilt.android.AndroidEntryPoint
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * [Bước 10 — Fragment] Bản đồ 3 màn Dễ → Khó của game Standard (F21, F22, F33; prototype "Bản đồ 3 màn"). Chủ: C.
 * Màn đã xong ⇒ mở Kết quả (có nút làm lại); màn đang làm / chưa làm ⇒ vào làm bài.
 */
@AndroidEntryPoint
class StageListFragment : Fragment(R.layout.fragment_stage_list) {

    private val viewModel: StageListViewModel by viewModels()
    private var _binding: FragmentStageListBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentStageListBinding.bind(view)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        collectWhenStarted(viewModel.uiState) { state ->
            renderState(
                state, binding.scrollContent, binding.stateLoading, binding.stateEmpty, binding.stateError,
                onRetry = { findNavController().navigateUp() }
            )
            if (state is UiState.Success) render(state.data)
        }
    }

    private fun render(game: GameCard) {
        val context = requireContext()
        // Tiêu đề giữa "Quiz: <tên bài>" + 3 nhãn màu (kiểu game · loại câu · ngày tạo đầy đủ)
        binding.toolbar.title = null
        binding.tvQuizName.text = game.topic
        binding.tvTagMode.text = getString(R.string.game_filter_standard)
        GameUi.styleTag(binding.tvTagMode, R.color.game_teal_soft, R.color.game_teal_strong)
        binding.tvTagType.text = GameUi.typeLabel(context, game.questionType)
        GameUi.styleTag(binding.tvTagType, R.color.game_sun_soft, R.color.game_sun_strong)
        binding.tvTagCreated.text = getString(
            R.string.game_created_on,
            DATE_FORMAT.format(Instant.ofEpochMilli(game.createdAt).atZone(com.aistudymentor.utils.DateUtils.VN_ZONE))
        )
        GameUi.styleTag(binding.tvTagCreated, R.color.history_info_soft, R.color.history_info)

        // Tổng quan
        // Điểm tạm ẩn ⇒ tổng quan theo số câu đúng (lần làm tốt nhất mỗi màn) / tổng số câu
        val bestCorrect = game.stages.sumOf { it.bestCorrect ?: 0 }
        val totalQuestions = game.stages.sumOf { it.questionCount }
        val percent = if (totalQuestions > 0) bestCorrect * 100 / totalQuestions else 0
        binding.progressRing.setProgressCompat(percent, false)
        binding.tvPercent.text = "$percent%"
        binding.tvTotalPoints.text = getString(
            R.string.game_stages_points, bestCorrect, totalQuestions
        )
        binding.tvDoneSummary.text = getString(R.string.game_stages_done, game.doneStages, game.stages.size, game.rewardedXp)

        // Các màn
        binding.layoutStages.removeAllViews()
        game.stages.forEach { stage ->
            val item = ItemStageBinding.inflate(LayoutInflater.from(context), binding.layoutStages, false)
            bindStage(item, stage)
            binding.layoutStages.addView(item.root)
        }

        // Nút dưới cùng: màn đang làm dở, hoặc màn đầu tiên chưa xong
        val next = game.stages.firstOrNull { it.isInProgress } ?: game.stages.firstOrNull { !it.isDone }
        binding.btnContinue.isVisible = next != null
        if (next != null) {
            binding.btnContinue.text = getString(
                if (next.isInProgress) R.string.game_stage_continue_button else R.string.game_stage_start_button, next.index + 1
            )
            binding.btnContinue.setOnClickListener { openQuiz(next.quizLocalId) }
        }
    }

    private fun bindStage(item: ItemStageBinding, stage: StageCard) {
        val context = requireContext()
        val difficulty = GameUi.difficultyLabel(context, stage.difficulty)
        item.tvStageTitle.text = getString(R.string.game_stage_title, stage.index + 1, difficulty)

        val (soft, strong) = GameUi.difficultyColors(stage.difficulty)
        item.tvContinueTag.isVisible = stage.isInProgress && !stage.isDone
        GameUi.styleTag(item.tvContinueTag, R.color.game_teal_soft, R.color.game_teal_strong)
        item.progressStage.isVisible = stage.isInProgress && !stage.isDone

        when {
            stage.isDone -> {
                item.layoutMedal.backgroundTintList = ColorStateList.valueOf(GameUi.color(context, R.color.game_ok_soft))
                item.imgMedal.isVisible = true
                item.imgMedal.imageTintList = ColorStateList.valueOf(GameUi.color(context, R.color.game_ok))
                item.tvMedal.isVisible = false
                item.tvStageDesc.text = getString(
                    R.string.game_stage_done_desc, stage.bestCorrect ?: 0, stage.questionCount
                )
                item.tvStageXp.text = getString(R.string.game_stage_done_xp, stage.rewardedXp ?: 0)
                item.imgTrailing.setImageResource(R.drawable.ic_game_repeat)
                item.root.setOnClickListener {
                    val attempt = stage.lastDoneAttemptLocalId
                    if (attempt != null) openResult(attempt) else openQuiz(stage.quizLocalId)
                }
            }
            else -> {
                val active = stage.isInProgress
                item.layoutMedal.backgroundTintList =
                    ColorStateList.valueOf(GameUi.color(context, if (active) R.color.game_teal else soft))
                item.imgMedal.isVisible = false
                item.tvMedal.isVisible = true
                item.tvMedal.text = (stage.index + 1).toString()
                item.tvMedal.setTextColor(GameUi.color(context, if (active) R.color.game_on_teal else strong))
                item.root.strokeColor = GameUi.color(context, if (active) R.color.game_teal else R.color.game_line)
                item.root.strokeWidth = ((if (active) 2 else 1) * resources.displayMetrics.density).toInt()
                if (active) {
                    item.tvStageDesc.text = getString(
                        R.string.game_stage_progress_desc, stage.inProgressAnswered, stage.questionCount
                    )
                    item.tvStageXp.isVisible = false
                    item.progressStage.progress = (stage.progress * 100).roundToInt()
                } else {
                    item.tvStageDesc.text = getString(R.string.game_stage_todo_desc, stage.questionCount)
                    item.tvStageXp.text = getString(R.string.game_stage_todo_xp, stage.xpReward)
                }
                item.imgTrailing.isVisible = !active
                item.imgTrailing.setImageResource(R.drawable.ic_game_chevron_right)
                item.root.setOnClickListener { openQuiz(stage.quizLocalId) }
            }
        }
    }

    private fun openQuiz(quizLocalId: Long) =
        findNavController().navigate(R.id.quizPlayFragment, bundleOf(AppConstants.NavArgs.QUIZ_ID to quizLocalId))

    private fun openResult(attemptLocalId: Long) =
        findNavController().navigate(R.id.quizResultFragment, bundleOf(AppConstants.NavArgs.ATTEMPT_LOCAL_ID to attemptLocalId))

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    }
}
