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

            // Luôn có nhãn trạng thái: "Hoàn thành" khi mọi màn đã làm xong, ngược lại "Chưa hoàn thành"
            binding.tvStatusTag.isVisible = true
            if (game.isCompleted) {
                binding.tvStatusTag.setText(R.string.game_tag_completed)
                GameUi.styleTag(binding.tvStatusTag, R.color.game_ok_soft, R.color.game_ok, R.drawable.ic_game_check)
            } else {
                binding.tvStatusTag.setText(R.string.game_tag_not_completed)
                GameUi.styleTag(binding.tvStatusTag, R.color.game_surface_2, R.color.game_code_comment)
            }

            // Standard: 3 thanh tiến độ · Exam / Practice: điểm cao nhất
            val isStandard = game.gameMode == GameMode.STANDARD
            binding.layoutStages.isVisible = isStandard
            binding.tvBest.isVisible = true
            if (isStandard) {
                // Standard: hàng dưới ghi số màn đã xong (không để trống cạnh nút xóa)
                binding.tvBest.text = context.getString(R.string.game_stages_done_short, game.doneStages, game.stages.size)
                listOf(binding.progressStage1, binding.progressStage2, binding.progressStage3).forEachIndexed { i, bar ->
                    bar.progress = ((game.stages.getOrNull(i)?.progress ?: 0f) * 100).toInt()
                }
            } else {
                val stage = game.stages.firstOrNull()
                binding.tvBest.text = when {
                    stage?.bestScore == null -> context.getString(R.string.game_not_played)
                    // Điểm tạm ẩn ⇒ mọi chế độ hiện số câu đúng cao nhất
                    else -> context.getString(R.string.game_best_score, "${stage.bestCorrect ?: 0}/${stage.questionCount}")
                }
            }
        }
    }

    private object Diff : DiffUtil.ItemCallback<GameCard>() {
        override fun areItemsTheSame(oldItem: GameCard, newItem: GameCard) = oldItem.gameLocalId == newItem.gameLocalId
        override fun areContentsTheSame(oldItem: GameCard, newItem: GameCard) = oldItem == newItem
    }
}
