package com.aistudymentor.ui.game

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.R
import com.aistudymentor.databinding.ItemGameBinding
import com.aistudymentor.usecase.game.GameCard
import com.aistudymentor.utils.AppConstants.GameMode

/** Thẻ game trong thư viện (prototype "Danh sách game"). */
class GameAdapter(
    private val onClick: (GameCard) -> Unit,
    private val onDelete: (GameCard) -> Unit
) : ListAdapter<GameCard, GameAdapter.Holder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemGameBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    inner class Holder(private val binding: ItemGameBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(game: GameCard) {
            val context = binding.root.context
            binding.root.setOnClickListener { onClick(game) }
            binding.btnDelete.setOnClickListener { onDelete(game) }
            binding.tvTopic.text = game.topic.orEmpty()
            binding.tvType.text = GameUi.typeLabel(context, game.questionType)

            // Nhãn kiểu game
            when (game.gameMode) {
                GameMode.STANDARD -> {
                    binding.tvModeTag.text = context.getString(R.string.game_tag_standard)
                    GameUi.styleTag(binding.tvModeTag, R.color.game_teal_soft, R.color.game_teal_strong)
                }
                GameMode.EXAM -> {
                    val stage = game.stages.firstOrNull()
                    binding.tvModeTag.text = context.getString(
                        R.string.game_tag_exam, stage?.questionCount ?: 0, stage?.timeLimitMinutes ?: 0
                    )
                    GameUi.styleTag(binding.tvModeTag, R.color.game_coral_soft, R.color.game_coral_strong, R.drawable.ic_game_timer)
                }
                else -> {
                    binding.tvModeTag.text = context.getString(R.string.game_tag_practice)
                    GameUi.styleTag(binding.tvModeTag, R.color.game_sun_soft, R.color.game_sun_strong)
                }
            }

            // "Hoàn thành" khi mọi màn đã làm xong
            binding.tvStatusTag.isVisible = game.isCompleted
            GameUi.styleTag(binding.tvStatusTag, R.color.game_ok_soft, R.color.game_ok, R.drawable.ic_game_check)

            // Standard: 3 thanh tiến độ · Exam / Practice: điểm cao nhất
            val isStandard = game.gameMode == GameMode.STANDARD
            binding.layoutStages.isVisible = isStandard
            binding.tvBest.isVisible = !isStandard
            if (isStandard) {
                listOf(binding.progressStage1, binding.progressStage2, binding.progressStage3).forEachIndexed { i, bar ->
                    bar.progress = ((game.stages.getOrNull(i)?.progress ?: 0f) * 100).toInt()
                }
            } else {
                val stage = game.stages.firstOrNull()
                binding.tvBest.text = when {
                    stage?.bestScore == null -> context.getString(R.string.game_not_played)
                    game.gameMode == GameMode.PRACTICE ->
                        context.getString(R.string.game_best_score, "${stage.bestCorrect ?: 0}/${stage.questionCount}")
                    else -> context.getString(
                        R.string.game_best_score, "${GameUi.points(stage.bestScore)}/${GameUi.points(stage.totalPoints)}"
                    )
                }
            }
        }
    }

    private object Diff : DiffUtil.ItemCallback<GameCard>() {
        override fun areItemsTheSame(oldItem: GameCard, newItem: GameCard) = oldItem.gameLocalId == newItem.gameLocalId
        override fun areContentsTheSame(oldItem: GameCard, newItem: GameCard) = oldItem == newItem
    }
}
