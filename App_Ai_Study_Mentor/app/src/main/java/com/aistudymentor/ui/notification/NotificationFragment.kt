package com.aistudymentor.ui.notification

import android.os.Bundle
import com.aistudymentor.ui.common.installPullToRefresh
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.R
import com.aistudymentor.data.local.entity.NotificationEntity
import com.aistudymentor.databinding.FragmentNotificationBinding
import com.aistudymentor.databinding.ItemNotificationBinding
import com.aistudymentor.utils.DateUtils
import com.aistudymentor.utils.collectWhenStarted
import dagger.hilt.android.AndroidEntryPoint

/** Màn Thông báo (F38–F41): mở từ chuông trên Home; chạm 1 thông báo ⇒ đã đọc (đồng bộ lên server). */
@AndroidEntryPoint
class NotificationFragment : Fragment(R.layout.fragment_notification) {
    private val viewModel: NotificationViewModel by viewModels()
    private var _binding: FragmentNotificationBinding? = null
    private val binding get() = _binding!!
    private val adapter = NotificationAdapter { viewModel.onClick(it) }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentNotificationBinding.bind(view)
        installPullToRefresh(binding.rvNotifications.parent as View) { binding.rvNotifications.isShown && binding.rvNotifications.canScrollVertically(-1) }
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.rvNotifications.layoutManager = LinearLayoutManager(requireContext())
        binding.rvNotifications.adapter = adapter
        collectWhenStarted(viewModel.state) { render(it) }
    }

    private fun render(state: NotificationViewModel.State) {
        binding.progressBar.isVisible = state is NotificationViewModel.State.Loading
        binding.tvEmpty.isVisible = state is NotificationViewModel.State.Empty
        adapter.submitList((state as? NotificationViewModel.State.Ready)?.items.orEmpty())
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.rvNotifications.adapter = null
        _binding = null
    }
}

private class NotificationAdapter(
    private val onClick: (NotificationEntity) -> Unit
) : ListAdapter<NotificationEntity, NotificationAdapter.Holder>(Diff) {

    class Holder(val b: ItemNotificationBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemNotificationBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val n = getItem(position)
        holder.b.vUnread.visibility = if (n.isRead) View.INVISIBLE else View.VISIBLE
        holder.b.tvTitle.text = n.title
        holder.b.tvBody.text = n.body
        holder.b.tvTime.text = DateUtils.formatVn(n.sentAt ?: n.createdAt)
        holder.b.root.setOnClickListener { onClick(n) }
    }

    private object Diff : DiffUtil.ItemCallback<NotificationEntity>() {
        override fun areItemsTheSame(a: NotificationEntity, b: NotificationEntity) = a.uid == b.uid
        override fun areContentsTheSame(a: NotificationEntity, b: NotificationEntity) = a == b
    }
}
