package com.aistudymentor.ui.profile

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentProfileBinding
import com.aistudymentor.ui.gamification.drawableRes
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.showToast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint

/**
 * Tab Hồ sơ: mở "Sửa hồ sơ học tập" (F03–F05), "Gửi phản hồi" (F59), đăng xuất (F02).
 * Sau thêm: thông tin tài khoản, bật / tắt 2FA (06, Mục 7.1).
 */
@AndroidEntryPoint
class ProfileFragment : Fragment(R.layout.fragment_profile) {

    private val viewModel: ProfileViewModel by viewModels()
    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentProfileBinding.bind(view)

        collectWhenStarted(viewModel.avatar) { equipped ->
            binding.imgAvatar.setImageResource(equipped.avatar?.drawableRes ?: R.drawable.ic_user)
        }
        binding.btnEditProfile.setOnClickListener {
            findNavController().navigate(R.id.action_profile_to_profileSetup)
        }
        binding.btnFeedback.setOnClickListener {
            findNavController().navigate(R.id.action_profile_to_feedback)
        }
        binding.btnSyncNow.setOnClickListener { viewModel.syncNow() }
        binding.btnLogout.setOnClickListener { viewModel.logout() }

        collectWhenStarted(viewModel.events) { event ->
            when (event) {
                is ProfileViewModel.Event.ConfirmLogout -> confirmLogout(event.pendingCount)
                is ProfileViewModel.Event.Error -> showToast(event.message)
                ProfileViewModel.Event.SyncRequested -> showToast(getString(R.string.profile_sync_requested))
            }
        }
    }

    /** Còn mục chưa sao lưu ⇒ hỏi lại trước khi đăng xuất (11, Mục 3.3). */
    private fun confirmLogout(pendingCount: Int) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.logout_pending_title)
            .setMessage(getString(R.string.logout_pending_message, pendingCount))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.logout_confirm) { _, _ -> viewModel.logout(force = true) }
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
