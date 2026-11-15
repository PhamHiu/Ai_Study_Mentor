package com.aistudymentor.ui.auth

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentLoginBinding
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import dagger.hilt.android.AndroidEntryPoint

/**
 * Màn Đăng nhập (F02). Đăng ký / Quên mật khẩu / 2FA làm ở giai đoạn Đăng nhập (06, Mục 7.1).
 * Chỉ hiển thị + chuyển thao tác cho [LoginViewModel] (luật A1).
 */
@AndroidEntryPoint
class LoginFragment : Fragment(R.layout.fragment_login) {

    private val viewModel: LoginViewModel by viewModels()
    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentLoginBinding.bind(view)

        binding.btnLogin.setOnClickListener {
            viewModel.login(binding.edtEmail.text?.toString().orEmpty(), binding.edtPassword.text?.toString().orEmpty())
        }
        collectWhenStarted(viewModel.uiState) { render(it) }
    }

    private fun render(state: UiState<Unit>) {
        binding.progressBar.isVisible = state is UiState.Loading
        binding.btnLogin.isEnabled = state !is UiState.Loading
        binding.tvError.isVisible = state is UiState.Error
        binding.tvError.text = (state as? UiState.Error)?.message
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
