package com.aistudymentor.ui.history

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.R
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.databinding.ItemHistoryMessageBinding
import com.aistudymentor.utils.DateUtils
import io.noties.markwon.Markwon

class HistoryMessageAdapter(
    private val markwon: Markwon,
    private val toggle: (String) -> Unit,
    private val open: ((MessageEntity) -> Unit)? = null
) : ListAdapter<MessageEntity, HistoryMessageAdapter.Holder>(DIFF) {
    private var pending: Set<String> = emptySet()
    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }
    class Holder(val binding: ItemHistoryMessageBinding) : RecyclerView.ViewHolder(binding.root)

    fun updatePending(value: Set<String>) {
        val changed = (pending - value) + (value - pending)
        pending = value
        currentList.forEachIndexed { index, item -> if (item.uid in changed) notifyItemChanged(index, "pending") }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemHistoryMessageBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = getItem(position)
        with(holder.binding) {
            val ai = item.sender == "ai"
            tvSender.setText(if (ai) R.string.history_sender_ai else R.string.history_sender_user)
            tvDate.text = DateUtils.formatVn(item.createdAt)
            val text = item.content.ifBlank {
                root.context.getString(if (item.localAttachmentUri != null || item.imageUrl != null)
                    R.string.history_attachment else R.string.history_pending_answer)
            }
            markwon.setMarkdown(tvContent, text)
            tvAttachment.isVisible = item.content.isNotBlank() && (item.localAttachmentUri != null || item.imageUrl != null)
            btnBookmark.isVisible = ai
            btnBookmark.isEnabled = item.uid !in pending
            btnBookmark.setText(if (item.bookmark) R.string.history_remove_bookmark else R.string.history_save_answer)
            btnBookmark.setOnClickListener { toggle(item.uid) }
            btnOpen.isVisible = open != null
            btnOpen.setOnClickListener { open?.invoke(item) }
        }
    }

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == "pending" }) {
            holder.binding.btnBookmark.isEnabled = getItem(position).uid !in pending
        } else super.onBindViewHolder(holder, position, payloads)
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<MessageEntity>() {
            override fun areItemsTheSame(a: MessageEntity, b: MessageEntity) = a.uid == b.uid
            override fun areContentsTheSame(a: MessageEntity, b: MessageEntity) = a == b
        }
    }
}
