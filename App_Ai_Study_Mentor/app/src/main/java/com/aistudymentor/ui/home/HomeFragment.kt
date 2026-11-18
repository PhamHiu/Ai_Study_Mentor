package com.aistudymentor.ui.home

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import androidx.recyclerview.widget.LinearLayoutManager
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentHomeBinding
import com.aistudymentor.ui.gamification.drawableRes
import com.aistudymentor.ui.history.HistoryAdapter
import com.aistudymentor.ui.history.openHistoryConversation
import com.aistudymentor.usecase.home.HomeSummary
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import dagger.hilt.android.AndroidEntryPoint
import java.text.NumberFormat
import java.util.Locale

/** Home chỉ render dữ liệu Room từ ViewModel; xem gợi ý không cộng XP. */
@AndroidEntryPoint
class HomeFragment : Fragment(R.layout.fragment_home) {
    private val viewModel: HomeViewModel by viewModels()
    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private val numbers = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"))

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val views = FragmentHomeBinding.bind(view)
        _binding = views
        val adapter = HistoryAdapter { item ->
            findNavController().navigate(R.id.action_home_to_chat, Bundle().apply {
                putLong(com.aistudymentor.utils.AppConstants.NavArgs.CONVERSATION_LOCAL_ID, item.localId)
            })
        }
        views.rvRecent.layoutManager = LinearLayoutManager(requireContext())
        views.rvRecent.adapter = adapter
        views.btnHistory.setOnClickListener { openTab(R.id.historyFragment) }
        views.btnAllHistory.setOnClickListener { openTab(R.id.historyFragment) }
        collectWhenStarted(viewModel.displayName) { name ->
            views.tvDisplayName.text = name ?: getString(R.string.nav_home)
            views.tvAvatarInitials.text = name?.split(Regex("\\s+"))?.takeLast(2)
                ?.mapNotNull { it.firstOrNull()?.uppercaseChar() }?.joinToString("").orEmpty().ifBlank { "AI" }
        }
        collectWhenStarted(viewModel.avatar) { equipped ->
            val avatar = equipped.avatar
            views.imgAvatar.isVisible = avatar != null
            views.tvAvatarInitials.isVisible = avatar == null
            if (avatar != null) views.imgAvatar.setImageResource(avatar.drawableRes)
        }
        collectWhenStarted(viewModel.recent) { rows ->
            adapter.submitList(rows)
            views.tvRecentEmpty.isVisible = rows.isEmpty()
        }
        views.btnGame.setOnClickListener { openTab(R.id.gameListFragment) }
        views.btnProfile.setOnClickListener { openTab(R.id.profileFragment) }
        views.btnBookmarks.setOnClickListener { findNavController().navigate(R.id.bookmarkFragment) }
        views.btnRewards.setOnClickListener { findNavController().navigate(R.id.rewardFragment) }
        views.btnOpenChat.setOnClickListener { findNavController().navigate(R.id.action_home_to_chat) }

        val openCamera = View.OnClickListener {
            findNavController().navigate(R.id.action_home_to_chat, Bundle().apply {
                putBoolean(com.aistudymentor.utils.AppConstants.NavArgs.OPEN_CAMERA, true)
            })
        }
        views.btnCapture.setOnClickListener(openCamera)
        views.btnAskCamera.setOnClickListener(openCamera)
        views.usagePanel.tvUsageError.setOnClickListener { viewModel.retry() }
        collectWhenStarted(viewModel.usage) { usage ->
            with(views.usagePanel) {
                usageContent.isVisible = usage != null
                tvUsageHint.isVisible = usage != null
                tvUsageError.isVisible = usage == null
                if (usage != null) {
                    fun show(used: Int, limit: Int, text: android.widget.TextView,
                        bar: com.google.android.material.progressindicator.LinearProgressIndicator) {
                        text.text = getString(R.string.d_usage, used, limit)
                        bar.setProgressCompat(if (limit <= 0) 0 else
                            (used.toDouble() / limit * 100).toInt().coerceIn(0, 100), false)
                        bar.contentDescription = text.text
                    }
                    show(usage.chatUsed, usage.chatLimit, tvChatUsage, progressChatUsage)
                    show(usage.gameUsed, usage.gameLimit, tvGameUsage, progressGameUsage)
                }
            }
        }

        val savedScrollY = viewModel.scrollY
        var restoreScroll = true
        views.scrollContent.setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, y, _, _ ->
            if (!restoreScroll) viewModel.saveScrollPosition(y)
        })
        collectWhenStarted(viewModel.uiState) { state ->
            renderState(state, views.scrollContent, views.stateLoading, views.stateEmpty, views.stateError,
                emptyMessage = getString(R.string.home_missing_profile), onRetry = viewModel::retry)
            if (state is UiState.Success) {
                render(state.data)
                views.scrollContent.post {
                    if (_binding === views && restoreScroll) {
                        views.scrollContent.post {
                            if (_binding === views && restoreScroll) {
                                views.scrollContent.scrollTo(0, savedScrollY)
                                restoreScroll = false
                            }
                        }
                    }
                }
            }
        }
    }

    private fun render(summary: HomeSummary) = with(binding) {
        val xp = summary.xp
        tvLevel.text = getString(R.string.home_level, numbers.format(xp.level))
        tvTotalXp.text = getString(R.string.home_total_xp, numbers.format(xp.totalXp))
        val span = summary.levelSpan
        tvLevelProgress.text = if (span == null) getString(R.string.home_max_level)
            else getString(R.string.home_level_progress, numbers.format(summary.earnedInLevel), numbers.format(span))
        tvNextLevel.text = summary.remainingToNext?.let {
            getString(R.string.home_next_level, numbers.format(it), numbers.format(xp.level + 1))
        }.orEmpty()
        tvNextLevel.isVisible = span != null
        progressXp.setProgressCompat(summary.progressPercent, false)
        progressXp.contentDescription = tvLevelProgress.text
        tvWeeklyXp.text = getString(R.string.d_weekly_xp, numbers.format(xp.weeklyXp))
        tvCurrentStreak.text = getString(R.string.d_streak_current, numbers.format(xp.currentStreak))
        tvLongestStreak.text = getString(R.string.d_streak_best, numbers.format(xp.longestStreak))
        tvTopicsEmpty.isVisible = summary.topics.isEmpty()
        val topic = summary.topics.firstOrNull()
        tvSuggestedTopic.text = topic?.title
        tvSuggestedTopic.isVisible = topic != null
        topicActions.isVisible = topic != null
        btnTopicOpen.setOnClickListener { topic?.let { openHistoryConversation(it.localId) } }
        btnTopicPractice.setOnClickListener {
            topic?.let {
                findNavController().navigate(R.id.gameListFragment, Bundle().apply {
                    putString(com.aistudymentor.utils.AppConstants.NavArgs.SUGGESTED_GAME_TOPIC, it.title)
                })
            }
        }
    }

    /** Lối tắt sang tab dùng cùng quy tắc lưu/khôi phục back stack của BottomNav. */
    private fun openTab(destination: Int) {
        findNavController().navigate(destination, null, navOptions {
            launchSingleTop = true
            restoreState = true
            popUpTo(R.id.homeFragment) { saveState = true }
        })
    }

    override fun onDestroyView() {
        binding.rvRecent.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
