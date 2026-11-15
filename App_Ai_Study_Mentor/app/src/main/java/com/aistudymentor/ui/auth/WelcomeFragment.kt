package com.aistudymentor.ui.auth

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentWelcomeBinding

/**
 * Màn Chào mừng (prototype m-welcome) — mở khi chưa đăng nhập. Chỉ điều hướng, không có nghiệp vụ
 * nên không cần ViewModel.
 */
class WelcomeFragment : Fragment(R.layout.fragment_welcome) {

    private var _binding: FragmentWelcomeBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentWelcomeBinding.bind(view)
        binding.btnRegister.setOnClickListener { findNavController().navigate(R.id.action_welcome_to_register) }
        binding.btnLogin.setOnClickListener { findNavController().navigate(R.id.action_welcome_to_login) }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
