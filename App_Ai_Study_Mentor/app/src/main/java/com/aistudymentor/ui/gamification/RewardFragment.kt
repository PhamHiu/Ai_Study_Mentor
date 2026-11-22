package com.aistudymentor.ui.gamification

import android.os.Bundle
import com.aistudymentor.ui.common.installPullToRefresh
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentRewardBinding
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import com.aistudymentor.utils.showToast
import dagger.hilt.android.AndroidEntryPoint

/** F33–F36: xem cấp độ, nhận thưởng và dùng avatar/theme đã nhận. */
@AndroidEntryPoint
class RewardFragment : Fragment(R.layout.fragment_reward) {
    private val viewModel: RewardViewModel by viewModels()
    private var _binding: FragmentRewardBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentRewardBinding.bind(view)
        installPullToRefresh(binding.rvRewards.parent as View) { binding.rvRewards.isShown && binding.rvRewards.canScrollVertically(-1) }
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        val header = RewardHeaderAdapter({ viewModel.equip(null) }, { viewModel.useTheme(null) })
        val rewards = RewardAdapter(viewModel::claim, viewModel::equip, viewModel::useTheme)
        // Tên thưởng 18sp cần đủ chỗ; chữ hệ thống lớn tự giảm số cột.
        val availableWidth = resources.configuration.screenWidthDp - 26
        val minCardWidth = 150 * resources.configuration.fontScale.coerceAtLeast(1f)
        val columns = (availableWidth / minCardWidth).toInt().coerceIn(1, 3)
        binding.rvRewards.layoutManager = GridLayoutManager(requireContext(), columns).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int) =
                    if (position == 0 || rewards.isSection(position - 1)) columns else 1
            }
        }
        val inset = (13 * resources.displayMetrics.density).toInt()
        binding.rvRewards.setPadding(inset, 0, inset, binding.rvRewards.paddingBottom)
        binding.rvRewards.adapter = ConcatAdapter(header, rewards)
        // MainActivity giữ inset trên/trái/phải; màn con ẩn BottomNav tự chừa đáy.
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { root, insets ->
            root.updatePadding(bottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
        collectWhenStarted(viewModel.uiState) { state ->
            renderState(state, binding.rvRewards, binding.stateLoading, binding.stateEmpty, binding.stateError,
                emptyMessage = getString(R.string.home_missing_profile), onRetry = viewModel::retry)
            if (state is UiState.Success) {
                header.submitContent(state.data)
                rewards.submitRewards(state.data.rewards.map {
                    val avatar = com.aistudymentor.utils.RewardAvatar.fromValue(it.reward.rewardValue)
                    val theme = com.aistudymentor.utils.RewardTheme.fromRewardValue(it.reward.rewardValue)
                    RewardRow(it, it.reward.rewardId in state.data.claiming,
                        equipped = when (it.reward.rewardType) {
                            "avatar" -> avatar != null && avatar == state.data.equipped.avatar
                            "theme" -> theme != null && theme == state.data.theme
                            else -> false
                        },
                        equipping = state.data.equipping || state.data.changingTheme)
                }, state.data.achievements)
            }
        }
        collectWhenStarted(viewModel.message) { showToast(it) }
    }

    override fun onDestroyView() {
        binding.rvRewards.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
