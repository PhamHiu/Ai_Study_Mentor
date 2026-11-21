package com.aistudymentor.ui.chat

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.R
import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.databinding.ItemChatPanelConversationBinding
import com.aistudymentor.ui.history.historyDateLabel
import com.aistudymentor.ui.history.historySubjectLabel

/**
 * Dòng gọn trong bảng lịch sử nhanh của Chat (☰): tên 1 dòng · môn · ngày · bookmark nhỏ khi đã lưu.
 * Hội thoại đang mở ([currentLocalId]) được tô nền teal nhạt. Chủ: B.
 */
class ChatPanelAdapter(private val open: (HistoryItemDto) -> Unit) :
    ListAdapter<HistoryItemDto, ChatPanelAdapter.Holder>(DIFF) {

    class Holder(val binding: ItemChatPanelConversationBinding) : RecyclerView.ViewHolder(binding.root)

    var currentLocalId: Long = -1L
        set(value) {
            if (field != value) { field = value; if (itemCount > 0) notifyItemRangeChanged(0, itemCount) }
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemChatPanelConversationBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = getItem(position)
        with(holder.binding) {
            val context = root.context
            tvPanelTitle.text = item.title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.history_title_fallback)
            tvPanelMeta.text = context.getString(R.string.d_v5_home_meta,
                context.historySubjectLabel(item.subject), context.historyDateLabel(item.updatedAt))
            ivPanelSaved.isVisible = item.isSaved
            rowRoot.isSelected = item.localId == currentLocalId
            rowRoot.setOnClickListener { open(item) }
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<HistoryItemDto>() {
            override fun areItemsTheSame(a: HistoryItemDto, b: HistoryItemDto) = a.uid == b.uid
            override fun areContentsTheSame(a: HistoryItemDto, b: HistoryItemDto) = a == b
        }
    }
}
