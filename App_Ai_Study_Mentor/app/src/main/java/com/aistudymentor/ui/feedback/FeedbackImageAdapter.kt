package com.aistudymentor.ui.feedback

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import coil3.load
import com.aistudymentor.databinding.ItemFeedbackImageBinding
import com.aistudymentor.utils.AppConstants

/**
 * Lưới ô vuông nhỏ của màn Gửi phản hồi: các ảnh đã chọn (bấm ✕ để bỏ) + ô "Thêm ảnh" ở cuối khi chưa đủ
 * [AppConstants.Feedback.MAX_IMAGES]. Cạnh mỗi ô = bề rộng lưới / [spanCount].
 */
class FeedbackImageAdapter(
    private val spanCount: Int,
    private val onAdd: () -> Unit,
    private val onRemove: (String) -> Unit
) : RecyclerView.Adapter<FeedbackImageAdapter.Holder>() {

    private var images: List<String> = emptyList()

    fun submit(list: List<String>) {
        images = list
        notifyDataSetChanged()                                   // tối đa 6 ô ⇒ vẽ lại cả lưới là đủ
    }

    private val showAdd get() = images.size < AppConstants.Feedback.MAX_IMAGES

    override fun getItemCount() = images.size + if (showAdd) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemFeedbackImageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.root.layoutParams.height = parent.measuredWidth / spanCount   // ô vuông
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val b = holder.binding
        val uri = images.getOrNull(position)
        b.layoutAdd.isVisible = uri == null
        b.imgThumb.isVisible = uri != null
        b.btnRemove.isVisible = uri != null
        if (uri == null) {
            b.root.setOnClickListener { onAdd() }
        } else {
            b.root.setOnClickListener(null)
            b.imgThumb.load(uri)
            b.btnRemove.setOnClickListener { onRemove(uri) }
        }
    }

    class Holder(val binding: ItemFeedbackImageBinding) : RecyclerView.ViewHolder(binding.root)
}
