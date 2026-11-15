package com.aistudymentor.ui.game

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.R
import com.aistudymentor.databinding.ItemExamNavBinding
import com.google.android.material.color.MaterialColors

/** 1 ô số câu của bảng điều hướng Exam. */
data class ExamNavCell(val number: Int, val answered: Boolean, val current: Boolean, val flagged: Boolean)

/** Bảng số câu Exam (prototype "Bài kiểm tra Exam"): đang xem = nền đậm, đã làm = nền nhạt, đánh dấu xem lại = viền vàng. */
class ExamNavAdapter(
    private val onClick: (index: Int) -> Unit
) : ListAdapter<ExamNavCell, ExamNavAdapter.Holder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemExamNavBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    inner class Holder(private val binding: ItemExamNavBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(cell: ExamNavCell) {
            val context = binding.root.context
            val density = context.resources.displayMetrics.density
            binding.tvNumber.text = cell.number.toString()
            binding.tvNumber.setOnClickListener { onClick(cell.number - 1) }

            val (fill, stroke, text) = when {
                cell.current -> Triple(R.color.game_teal, R.color.game_teal, R.color.game_on_teal)
                cell.flagged -> Triple(android.R.color.transparent, R.color.game_sun, R.color.game_sun_strong)
                cell.answered -> Triple(R.color.game_teal_soft, R.color.game_teal_soft, R.color.game_teal_strong)
                else -> Triple(android.R.color.transparent, R.color.game_line, 0)
            }
            binding.tvNumber.background = GradientDrawable().apply {
                cornerRadius = 9 * density
                setColor(GameUi.color(context, fill))
                setStroke((1.5f * density).toInt(), GameUi.color(context, stroke))
            }
            binding.tvNumber.setTextColor(
                if (text != 0) GameUi.color(context, text)
                else MaterialColors.getColor(binding.tvNumber, com.google.android.material.R.attr.colorOnSurface)
            )
        }
    }

    private object Diff : DiffUtil.ItemCallback<ExamNavCell>() {
        override fun areItemsTheSame(oldItem: ExamNavCell, newItem: ExamNavCell) = oldItem.number == newItem.number
        override fun areContentsTheSame(oldItem: ExamNavCell, newItem: ExamNavCell) = oldItem == newItem
    }
}
