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
import kotlinx.coroutines.*

class HistoryMessageAdapter(
    private val markwon: Markwon,
    private val toggle: (String) -> Unit,
    private val open: ((MessageEntity) -> Unit)? = null,
    private val attachmentScope: CoroutineScope? = null,
    private val readAttachment: (suspend (String) -> com.aistudymentor.utils.AppResult<com.aistudymentor.data.remote.dto.history.HistoryAttachmentPage>)? = null,
    private val openAttachment: ((String) -> Unit)? = null
) : ListAdapter<MessageEntity, HistoryMessageAdapter.Holder>(DIFF) {
    private var pending: Set<String> = emptySet()
    private var reviewStatus: Map<Long, Boolean> = emptyMap()
    fun updateReviewStatus(value: Map<Long, Boolean>) {
        if (value != reviewStatus) {
            reviewStatus = value
            if (itemCount > 0) notifyItemRangeChanged(0, itemCount)
        }
    }
    private var conversations = emptyMap<Long, com.aistudymentor.data.remote.dto.history.HistoryItemDto>()
    fun updateConversations(rows: List<com.aistudymentor.data.remote.dto.history.HistoryItemDto>) {
        val next = rows.associateBy { it.localId }
        if (conversations != next) {
            conversations = next
            if (itemCount > 0) notifyItemRangeChanged(0, itemCount)
        }
    }
    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }
    class Holder(val binding: ItemHistoryMessageBinding) : RecyclerView.ViewHolder(binding.root) {
        var attachmentJob: Job? = null
    }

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
            tvSubjectIcon.isVisible = open != null
            tvSubjectIcon.bindHistorySubject(conversations[item.conversationLocalId]?.subject)
            val reviewed = reviewStatus[item.conversationLocalId]
            tvReviewTag.isVisible = open != null && reviewed != null
            tvReviewTag.setText(if (reviewed == true) R.string.d_reviewed_today else R.string.d_review_xp)
            tvReviewTag.setTextColor(com.aistudymentor.utils.ThemeColors.getColor(root.context,
                if (reviewed == true) R.color.ok else R.color.sun_strong))
            tvReviewTag.backgroundTintList = android.content.res.ColorStateList.valueOf(
                com.aistudymentor.utils.ThemeColors.getColor(root.context,
                    if (reviewed == true) R.color.ok_soft else R.color.sun_soft))
            tvSender.setText(if (ai) R.string.history_sender_ai else R.string.history_sender_user)
            val conversation = conversations[item.conversationLocalId]
            if (open != null && conversation != null) tvSender.text = conversation.title
            tvDate.text = if (open != null && conversation != null)
                root.context.historySubjectLabel(conversation.subject) + " · " + root.context.historyDateLabel(DateUtils.toIso(item.createdAt))
            else DateUtils.formatVn(item.createdAt)
            val text = item.content.ifBlank {
                root.context.getString(if (item.localAttachmentUri != null || item.imageUrl != null)
                    R.string.history_attachment else R.string.history_pending_answer)
            }
            val preview = if (open != null) text.replace(Regex("\\n\\s*\\n"), " ") else text
            markwon.setMarkdown(tvContent, preview)
            tvContent.setTextAppearance(if (open != null) R.style.TextAppearance_PartD_Small
                else R.style.TextAppearance_PartD_Body)
            tvContent.setTextColor(com.aistudymentor.utils.ThemeColors.getColor(root.context, R.color.ink_2))
            tvContent.maxLines = if (open != null) 4 else Int.MAX_VALUE
            tvContent.ellipsize = if (open != null) android.text.TextUtils.TruncateAt.END else null
            tvContent.setTextIsSelectable(open == null)
            root.setOnClickListener(if (open != null) android.view.View.OnClickListener { open.invoke(item) } else null)
            bindAttachment(holder, item)
            btnBookmark.isVisible = ai
            btnBookmark.isEnabled = item.uid !in pending
            btnBookmark.text = ""
            btnBookmark.contentDescription = root.context.getString(
                if (item.bookmark) R.string.history_remove_bookmark else R.string.history_save_answer)
            btnBookmark.setIconResource(if (item.bookmark) R.drawable.ic_chat_bookmark_filled else R.drawable.ic_chat_bookmark)
            btnBookmark.setOnClickListener { toggle(item.uid) }

        }
    }

    private fun bindAttachment(holder: Holder, item: MessageEntity) = with(holder.binding) {
        holder.attachmentJob?.cancel()
        holder.attachmentJob = null
        ivAttachmentThumb.setImageDrawable(null)
        val hasFile = !item.localAttachmentUri.isNullOrBlank() || !item.imageUrl.isNullOrBlank()
        attachmentContainer.isVisible = open == null && hasFile && openAttachment != null
        attachmentContainer.setOnClickListener { openAttachment?.invoke(item.uid) }
        if (!attachmentContainer.isVisible) return@with
        tvAttachment.text = root.context.getString(R.string.history_attachment)
        tvAttachmentStatus.text = root.context.getString(R.string.d_attachment_loading)
        ivAttachmentThumb.layoutParams = ivAttachmentThumb.layoutParams.apply {
            height = (64 * root.resources.displayMetrics.density).toInt()
        }
        ivAttachmentThumb.setImageResource(R.drawable.ic_chat_file)
        val reader = readAttachment ?: return@with
        holder.attachmentJob = attachmentScope?.launch {
            val result = reader(item.uid)
            ensureActive()
            when (result) {
                is com.aistudymentor.utils.AppResult.Success -> {
                    val file = result.data
                    tvAttachment.text = file.displayName
                    tvAttachmentStatus.text = root.context.getString(R.string.d_attachment_open)
                    if (file.bitmap != null) {
                        ivAttachmentThumb.layoutParams = ivAttachmentThumb.layoutParams.apply {
                            height = (160 * root.resources.displayMetrics.density).toInt()
                        }
                        ivAttachmentThumb.setImageBitmap(file.bitmap)
                    }
                }
                is com.aistudymentor.utils.AppResult.Error -> {
                    tvAttachmentStatus.text = result.message
                }
            }
        }
    }

    override fun onViewRecycled(holder: Holder) {
        holder.attachmentJob?.cancel()
        holder.attachmentJob = null
        holder.binding.ivAttachmentThumb.setImageDrawable(null)
        super.onViewRecycled(holder)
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
