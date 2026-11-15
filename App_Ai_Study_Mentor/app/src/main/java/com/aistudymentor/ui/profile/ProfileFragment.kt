package com.aistudymentor.ui.profile

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentProfileBinding
import dagger.hilt.android.AndroidEntryPoint

/**
 * Tab Hồ sơ: mở "Sửa hồ sơ học tập" (F03–F05) và "Gửi phản hồi" (F59).
 * Giai đoạn Đăng nhập sẽ thêm ProfileViewModel: thông tin tài khoản, bật / tắt 2FA, đăng xuất (06, Mục 7.1).
 */
@AndroidEntryPoint
class ProfileFragment : Fragment(R.layout.fragment_profile) {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentProfileBinding.bind(view)

        binding.btnEditProfile.setOnClickListener {
            findNavController().navigate(R.id.action_profile_to_profileSetup)
        }
        binding.btnFeedback.setOnClickListener {
            findNavController().navigate(R.id.action_profile_to_feedback)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
