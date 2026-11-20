package com.aistudymentor.ui.history

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.R
import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.databinding.ItemHistoryBinding

/** Dòng gọn có biểu tượng môn và trạng thái bookmark/offline theo prototype m-history. */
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
            tvSubjectIcon.bindHistorySubject(item.subject)
            tvTitle.text = item.title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.history_title_fallback)
            tvMeta.text = context.getString(R.string.history_row_meta,
                context.historySubjectLabel(item.subject), context.historyDateLabel(item.updatedAt), item.messageCount)
            ivBookmark.isVisible = item.hasBookmark
            divider.isVisible = position < itemCount - 1
            content.setOnClickListener { open(item) }
        }
    }

    // Khi append/remove ở cuối, DiffUtil không rebind dòng cũ cuối cùng để sửa divider.
    override fun onCurrentListChanged(previousList: MutableList<HistoryItemDto>, currentList: MutableList<HistoryItemDto>) {
        if (previousList.isNotEmpty() && currentList.isNotEmpty()) {
            val oldLast = currentList.indexOfFirst { it.uid == previousList.last().uid }
            if (oldLast >= 0) notifyItemChanged(oldLast)
            notifyItemChanged(currentList.lastIndex)
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<HistoryItemDto>() {
            override fun areItemsTheSame(a: HistoryItemDto, b: HistoryItemDto) = a.uid == b.uid
            override fun areContentsTheSame(a: HistoryItemDto, b: HistoryItemDto) = a == b
        }
    }
}
