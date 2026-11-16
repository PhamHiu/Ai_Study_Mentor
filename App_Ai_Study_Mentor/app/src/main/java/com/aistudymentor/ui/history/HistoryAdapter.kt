package com.aistudymentor.ui.history

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.R
import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.databinding.ItemHistoryBinding
import com.aistudymentor.utils.DateUtils

class HistoryAdapter(private val open: (HistoryItemDto) -> Unit) :
    ListAdapter<HistoryItemDto, HistoryAdapter.Holder>(DIFF) {
    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }

    class Holder(val binding: ItemHistoryBinding) : RecyclerView.ViewHolder(binding.root)
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = getItem(position)
        with(holder.binding) {
            val context = root.context
            tvTitle.text = item.title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.history_title_fallback)
            tvMeta.text = context.getString(R.string.history_item_meta, context.historySubjectLabel(item.subject), item.questionCount)
            tvSummary.text = item.summary?.takeIf { it.isNotBlank() } ?: context.getString(R.string.history_preview_fallback)
            tvDate.text = DateUtils.formatVn(DateUtils.parseIso(item.updatedAt))
            content.setOnClickListener { open(item) }
        }
    }
    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<HistoryItemDto>() {
            override fun areItemsTheSame(a: HistoryItemDto, b: HistoryItemDto) = a.uid == b.uid
            override fun areContentsTheSame(a: HistoryItemDto, b: HistoryItemDto) = a == b
        }
    }
}
