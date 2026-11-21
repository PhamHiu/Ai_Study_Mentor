package com.aistudymentor.ui.history

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.R
import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.databinding.ItemHistoryBinding
import com.aistudymentor.utils.ThemeColors

/** Dòng gọn có biểu tượng môn và trạng thái bookmark theo prototype m-history. */
class HistoryAdapter(
    private val compact: Boolean = false,
    /** Có ⇒ bấm bookmark để lưu / bỏ lưu cả hội thoại (trang Lịch sử); `null` ⇒ chỉ hiển thị. */
    private val onBookmark: ((HistoryItemDto) -> Unit)? = null,
    private val open: (HistoryItemDto) -> Unit
) :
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
            tvSubjectIcon.isVisible = !compact
            (tvTitle.parent as android.view.View).let { titleGroup ->
                val margins = titleGroup.layoutParams as android.view.ViewGroup.MarginLayoutParams
                margins.marginStart = if (compact) 0 else (12 * root.resources.displayMetrics.density).toInt()
                titleGroup.layoutParams = margins
            }
            tvTitle.text = item.title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.history_title_fallback)
            tvMeta.text = if (compact) context.getString(R.string.d_v5_home_meta,
                context.historySubjectLabel(item.subject), context.historyDateLabel(item.updatedAt))
            else context.getString(R.string.history_row_meta,
                context.historySubjectLabel(item.subject), context.historyDateLabel(item.updatedAt), item.messageCount)
            // Trang Lịch sử: luôn hiện — đã lưu ⇒ tô kín, chưa lưu ⇒ chỉ khung. Danh sách gọn (Home): nút ▶ thay bookmark.
            ivBookmark.isVisible = !compact
            ivContinue.isVisible = compact
            ivBookmark.setImageResource(if (item.isSaved) R.drawable.ic_chat_bookmark_filled else R.drawable.ic_chat_bookmark)
            ivBookmark.imageTintList = ColorStateList.valueOf(ThemeColors.getColor(context, R.color.teal))
            val toggle = onBookmark
            if (toggle != null) ivBookmark.setOnClickListener { toggle(item) } else ivBookmark.setOnClickListener(null)
            ivBookmark.isClickable = toggle != null   // đặt SAU setOnClickListener (hàm này tự bật clickable)
            ivBookmark.contentDescription = context.getString(
                if (item.isFavorite) R.string.history_unsave_conversation else R.string.history_save_conversation)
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
