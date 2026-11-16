package com.aistudymentor.ui.auth

import android.os.Bundle
import android.view.View
import androidx.core.text.HtmlCompat
import androidx.core.text.htmlEncode
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentForgotPasswordBinding
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import dagger.hilt.android.AndroidEntryPoint

/** Màn Quên mật khẩu (F02 — prototype m-forgot): 2 trạng thái nhập email / đã gửi. */
@AndroidEntryPoint
class ForgotPasswordFragment : Fragment(R.layout.fragment_forgot_password) {

    private val viewModel: ForgotPasswordViewModel by viewModels()
    private var _binding: FragmentForgotPasswordBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentForgotPasswordBinding.bind(view)

        binding.appBar.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnBackToLogin.setOnClickListener { findNavController().navigateUp() }
        binding.btnSend.setOnClickListener { viewModel.send(binding.edtEmail.text?.toString().orEmpty()) }
        binding.btnResend.setOnClickListener { viewModel.send(binding.edtEmail.text?.toString().orEmpty()) }
        binding.edtEmail.doAfterTextChanged { binding.tilEmail.error = null }

        collectWhenStarted(viewModel.uiState) { render(it) }
    }

    private fun render(state: UiState<String>) {
        val loading = state is UiState.Loading
        binding.progressBar.isVisible = loading
        binding.btnSend.isEnabled = !loading
        binding.btnResend.isEnabled = !loading
        binding.tilEmail.error = (state as? UiState.Error)?.message

        val sent = state is UiState.Success
        binding.groupForm.isVisible = !sent
        binding.groupSent.isVisible = sent
        if (state is UiState.Success) {
            binding.tvSent.text = HtmlCompat.fromHtml(
                getString(R.string.forgot_sent_body, state.data.htmlEncode()),   // email in đậm như prototype
                HtmlCompat.FROM_HTML_MODE_LEGACY
            )
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
