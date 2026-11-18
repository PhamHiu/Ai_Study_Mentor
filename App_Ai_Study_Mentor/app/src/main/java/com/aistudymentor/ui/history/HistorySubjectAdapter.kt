package com.aistudymentor.ui.history

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.R
import com.aistudymentor.databinding.ItemHistorySubjectBinding
import com.aistudymentor.usecase.history.HistorySubject

class HistorySubjectAdapter(private val open: (String) -> Unit) :
    ListAdapter<HistorySubject, HistorySubjectAdapter.Holder>(DIFF) {
    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }
    class Holder(val binding: ItemHistorySubjectBinding) : RecyclerView.ViewHolder(binding.root)
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemHistorySubjectBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = getItem(position)
        with(holder.binding) {
            tvSubjectIcon.bindHistorySubject(item.key)
            tvSubject.text = root.context.historySubjectLabel(item.key)
            tvCount.text = root.context.getString(R.string.history_subject_count, item.conversationCount)
            root.setOnClickListener { open(item.key) }
        }
    }
    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<HistorySubject>() {
            override fun areItemsTheSame(a: HistorySubject, b: HistorySubject) = a.key == b.key
            override fun areContentsTheSame(a: HistorySubject, b: HistorySubject) = a == b
        }
    }
}
