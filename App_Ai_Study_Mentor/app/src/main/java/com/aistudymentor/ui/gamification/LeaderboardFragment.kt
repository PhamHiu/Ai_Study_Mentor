package com.aistudymentor.ui.gamification

import android.os.Bundle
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
import com.aistudymentor.data.remote.dto.gamification.LeaderboardDto
import com.aistudymentor.databinding.FragmentLeaderboardBinding
import com.aistudymentor.databinding.ItemLeaderboardBinding
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import dagger.hilt.android.AndroidEntryPoint
import java.text.NumberFormat
import java.util.Locale

/** F37 — bảng xếp hạng tuần: top 50 toàn cầu theo XP tuần; hạng của tôi ghim ở cuối màn (prototype `m-leaderboard`). */
@AndroidEntryPoint
class LeaderboardFragment : Fragment(R.layout.fragment_leaderboard) {
    private val viewModel: LeaderboardViewModel by viewModels()
    private var _binding: FragmentLeaderboardBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val views = FragmentLeaderboardBinding.bind(view)
        _binding = views
        views.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        val adapter = LeaderboardAdapter()
        views.rvLeaderboard.layoutManager = LinearLayoutManager(requireContext())
        views.rvLeaderboard.adapter = adapter
        collectWhenStarted(viewModel.uiState) { state ->
            renderState(state, views.rvLeaderboard, views.stateLoading, views.stateEmpty, views.stateError,
                emptyMessage = getString(R.string.leaderboard_empty), onRetry = viewModel::retry)
            val data = (state as? UiState.Success)?.data
            adapter.myUid = data?.myEntry?.userUid
            adapter.submitList(data?.entries.orEmpty())
            renderMine(data?.myEntry)
        }
    }

    private fun renderMine(me: LeaderboardDto.EntryDto?) {
        binding.myEntry.root.isVisible = me != null
        if (me != null) binding.myEntry.bind(me, isMe = true)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.rvLeaderboard.adapter = null
        _binding = null
    }
}

private val xpFormat: NumberFormat = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"))

/** 1 dòng: hạng · tên (+ "Bạn") · cấp · XP tuần. */
private fun ItemLeaderboardBinding.bind(e: LeaderboardDto.EntryDto, isMe: Boolean) {
    val ctx = root.context
    val name = e.displayName?.takeIf { it.isNotBlank() } ?: ctx.getString(R.string.leaderboard_no_name)
    tvRank.text = e.rank.toString()
    tvName.text = if (isMe) ctx.getString(R.string.leaderboard_me, name) else name
    tvLevel.text = ctx.getString(R.string.leaderboard_level, e.level)
    tvXp.text = ctx.getString(R.string.leaderboard_xp, xpFormat.format(e.weeklyXp))
    root.isActivated = isMe
}

private class LeaderboardAdapter : ListAdapter<LeaderboardDto.EntryDto, LeaderboardAdapter.Holder>(Diff) {
    var myUid: String? = null

    class Holder(val b: ItemLeaderboardBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemLeaderboardBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val e = getItem(position)
        holder.b.bind(e, isMe = e.userUid == myUid)
    }

    private object Diff : DiffUtil.ItemCallback<LeaderboardDto.EntryDto>() {
        override fun areItemsTheSame(a: LeaderboardDto.EntryDto, b: LeaderboardDto.EntryDto) = a.userUid == b.userUid
        override fun areContentsTheSame(a: LeaderboardDto.EntryDto, b: LeaderboardDto.EntryDto) = a == b
    }
}
