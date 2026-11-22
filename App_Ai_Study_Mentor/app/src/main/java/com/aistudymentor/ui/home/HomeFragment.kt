package com.aistudymentor.ui.home

import android.os.Bundle
import com.aistudymentor.ui.common.installPullToRefresh
import android.view.View
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import androidx.recyclerview.widget.LinearLayoutManager
import coil3.load
import coil3.request.transformations
import coil3.transform.CircleCropTransformation
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentHomeBinding
import com.aistudymentor.ui.gamification.drawableRes
import com.aistudymentor.ui.history.HistoryAdapter
import com.aistudymentor.ui.history.openHistoryConversation
import com.aistudymentor.usecase.home.HomeSummary
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import com.aistudymentor.utils.showToast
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
        installPullToRefresh(views.scrollContent)                            // vuốt xuống ⇒ đồng bộ
        val adapter = HistoryAdapter(compact = true) { item ->
            findNavController().navigate(R.id.action_home_to_chat, Bundle().apply {
                putLong(com.aistudymentor.utils.AppConstants.NavArgs.CONVERSATION_LOCAL_ID, item.localId)
            })
        }
        views.rvRecent.layoutManager = LinearLayoutManager(requireContext())
        views.rvRecent.adapter = adapter
        views.btnAllHistory.setOnClickListener { openTab(R.id.historyFragment) }
        collectWhenStarted(viewModel.displayName) { name ->
            views.tvDisplayName.text = name ?: getString(R.string.d_home_name_empty)
            views.tvAvatarInitials.text = name?.split(Regex("\\s+"))?.takeLast(2)
                ?.mapNotNull { it.firstOrNull()?.uppercaseChar() }?.joinToString("").orEmpty().ifBlank { "AI" }
        }
        collectWhenStarted(viewModel.unreadNotifications) { count ->                                        // A4
            binding.tvNotificationBadge.isVisible = count > 0
            binding.tvNotificationBadge.text = if (count > 99) "99+" else count.toString()
            binding.btnNotifications.contentDescription =
                if (count > 0) getString(R.string.home_unread_notifications, count) else getString(R.string.home_open_notifications)
        }
        collectWhenStarted(viewModel.avatar) { renderAvatar() }
        collectWhenStarted(viewModel.accountPhotoUrl) { renderAvatar() }
        collectWhenStarted(viewModel.recent) { rows ->
            adapter.submitList(rows)
            views.tvRecentEmpty.isVisible = rows.isEmpty()
        }
        views.btnProfile.setOnClickListener { openTab(R.id.profileFragment) }
        views.btnEditName.setOnClickListener { showRenameDialog(viewModel.displayName.value.orEmpty()) }
        collectWhenStarted(viewModel.message) { showToast(it) }
        views.btnRewards.setOnClickListener { findNavController().navigate(R.id.rewardFragment) }
        views.btnNotifications.setOnClickListener { findNavController().navigate(R.id.notificationFragment) }   // A4
        views.btnOpenChat.setOnClickListener { findNavController().navigate(R.id.action_home_to_chat) }

        val openCamera = View.OnClickListener {
            findNavController().navigate(R.id.action_home_to_chat, Bundle().apply {
                putBoolean(com.aistudymentor.utils.AppConstants.NavArgs.OPEN_CAMERA, true)
            })
        }
        views.btnAskCamera.setOnClickListener(openCamera)
        views.usagePanel.cardUsageChat.setOnClickListener { findNavController().navigate(R.id.action_home_to_chat) }
        views.usagePanel.cardUsageGame.setOnClickListener { openTab(R.id.gameListFragment) }
        views.usagePanel.tvUsageError.setOnClickListener { viewModel.retry() }
        collectWhenStarted(viewModel.usage) { usage ->
            with(views.usagePanel) {
                usageContent.isVisible = usage != null
                tvUsageError.isVisible = usage == null
                if (usage != null) {
                    tvChatRemaining.text = numbers.format((usage.chatLimit.toLong() - usage.chatUsed).coerceAtLeast(0))
                    tvGameRemaining.text = numbers.format((usage.gameLimit.toLong() - usage.gameUsed).coerceAtLeast(0))
                    tvChatUsage.text = getString(R.string.d_v5_used, usage.chatUsed, usage.chatLimit)
                    tvGameUsage.text = getString(R.string.d_v5_used, usage.gameUsed, usage.gameLimit)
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

    /** Hộp thoại đổi tên hiển thị; để trống ⇒ xóa tên (Home hiện "Thêm tên của bạn"). */
    private fun showRenameDialog(current: String) {
        val density = resources.displayMetrics.density
        val input = android.widget.EditText(requireContext()).apply {
            setText(current)
            setSelection(text.length)
            hint = getString(R.string.d_home_rename_hint)
            filters = arrayOf(android.text.InputFilter.LengthFilter(MAX_NAME_LENGTH))
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS
            isSingleLine = true
        }
        val container = android.widget.FrameLayout(requireContext()).apply {
            val side = (24 * density).toInt()
            setPadding(side, (8 * density).toInt(), side, 0)
            addView(input)
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.d_home_rename_title)
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.d_home_rename_save) { _, _ -> viewModel.renameDisplayName(input.text.toString()) }
            .show()
        input.requestFocus()
    }

    private fun render(summary: HomeSummary) = with(binding) {
        val xp = summary.xp
        tvLevel.text = getString(R.string.home_level, numbers.format(xp.level))
        tvTotalXp.text = getString(R.string.home_total_xp, numbers.format(xp.totalXp))
        val span = summary.levelSpan
        tvLevelProgress.text = if (span == null) getString(R.string.home_max_level)
            else getString(R.string.d_v5_xp_caption, numbers.format(summary.earnedInLevel), numbers.format(span))
        tvNextLevel.text = summary.remainingToNext?.let {
            getString(R.string.d_v5_next_caption, numbers.format(it), numbers.format(xp.level + 1))
        }.orEmpty()
        tvNextLevel.isVisible = span != null
        progressXp.setProgressCompat(summary.progressPercent, false)
        progressXp.contentDescription = tvLevelProgress.text
        tvWeeklyXp.text = getString(R.string.d_v5_xp_value, numbers.format(xp.weeklyXp))
        tvCurrentStreak.text = getString(R.string.d_v5_day_value, numbers.format(xp.currentStreak))
        tvLongestStreak.text = getString(R.string.d_v5_day_value, numbers.format(xp.longestStreak))
        tvTopicsEmpty.isVisible = summary.topics.isEmpty()
        val topic = summary.topics.firstOrNull()
        tvSuggestedTopic.text = topic?.let { getString(R.string.d_v5_topic, it.title) }
        rowSuggestedTopic.isVisible = topic != null
        rowSuggestedTopic.setOnClickListener { topic?.let { openHistoryConversation(it.localId) } }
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

    private companion object {
        /** Độ dài tối đa tên hiển thị nhập ở Home. */
        const val MAX_NAME_LENGTH = 50
    }

    /** Avatar phần thưởng đang dùng > ảnh tài khoản Google / Facebook > chữ cái đầu của tên. */
    private fun renderAvatar() {
        val views = _binding ?: return
        val reward = viewModel.avatar.value.avatar
        val photo = viewModel.accountPhotoUrl.value.takeIf { reward == null }
        views.imgAvatar.isVisible = reward != null
        if (reward != null) views.imgAvatar.setImageResource(reward.drawableRes)
        views.imgAccountPhoto.isVisible = photo != null
        views.tvAvatarInitials.isVisible = reward == null && photo == null
        if (photo != null) {
            views.imgAccountPhoto.load(photo) {
                transformations(CircleCropTransformation())
                listener(onError = { _, _ ->                                 // tải ảnh lỗi ⇒ quay về chữ cái đầu
                    _binding?.let { it.imgAccountPhoto.isVisible = false; it.tvAvatarInitials.isVisible = true }
                })
            }
        }
    }
}
