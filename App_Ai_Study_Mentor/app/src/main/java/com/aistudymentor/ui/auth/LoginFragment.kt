package com.aistudymentor.ui.auth

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentLoginBinding
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import dagger.hilt.android.AndroidEntryPoint

/**
 * Màn Đăng nhập (F02 — prototype m-login): email/mật khẩu, Google, Facebook, quên mật khẩu, đăng ký.
 * 2FA làm ở giai đoạn sau. Chỉ hiển thị + chuyển thao tác cho [LoginViewModel] (luật A1).
 */
@AndroidEntryPoint
class LoginFragment : Fragment(R.layout.fragment_login) {

    private val viewModel: LoginViewModel by viewModels()
    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentLoginBinding.bind(view)

        binding.appBar.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnLogin.setOnClickListener {
            viewModel.login(binding.edtEmail.text?.toString().orEmpty(), binding.edtPassword.text?.toString().orEmpty())
        }
        binding.btnGoogle.setOnClickListener { viewModel.loginWithGoogle(requireActivity()) }
        binding.btnFacebook.setOnClickListener { viewModel.loginWithFacebook() }
        binding.btnForgot.setOnClickListener { findNavController().navigate(R.id.action_login_to_forgotPassword) }
        binding.btnRegister.setOnClickListener { findNavController().navigate(R.id.action_login_to_register) }
        // Gõ lại mật khẩu ⇒ bỏ thông báo lỗi cũ
        binding.edtPassword.doAfterTextChanged { binding.tilPassword.error = null }

        collectWhenStarted(viewModel.uiState) { render(it) }
    }

    private fun render(state: UiState<Unit>) {
        val loading = state is UiState.Loading
        binding.progressBar.isVisible = loading
        listOf(binding.btnLogin, binding.btnGoogle, binding.btnFacebook).forEach { it.isEnabled = !loading }
        binding.tilPassword.error = (state as? UiState.Error)?.message
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
