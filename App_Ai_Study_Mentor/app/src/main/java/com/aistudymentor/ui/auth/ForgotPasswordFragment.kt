package com.aistudymentor.ui.auth

import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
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

/**
 * Màn Quên mật khẩu (F02 — prototype v4.3 m-forgot + m-otp): 1 Fragment, 2 bước trình bày như 2 màn —
 * nhập email / nhập mã OTP 6 số. Back ở bước mã ⇒ về bước email. Đồng hồ gửi lại mã do ViewModel đếm.
 */
@AndroidEntryPoint
class ForgotPasswordFragment : Fragment(R.layout.fragment_forgot_password) {

    private val viewModel: ForgotPasswordViewModel by viewModels()
    private var _binding: FragmentForgotPasswordBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentForgotPasswordBinding.bind(view)

        binding.appBar.btnBack.setOnClickListener { goBack() }
        // Back hệ thống ở bước nhập mã ⇒ về bước nhập email (bật/tắt theo trạng thái trong render)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backToEmail)
        binding.btnSend.setOnClickListener { viewModel.send(binding.edtEmail.text?.toString().orEmpty()) }
        binding.btnResend.setOnClickListener { viewModel.send(binding.edtEmail.text?.toString().orEmpty()) }
        binding.btnVerify.setOnClickListener { viewModel.verify(binding.edtCode.text?.toString().orEmpty()) }
        binding.edtEmail.doAfterTextChanged { binding.tilEmail.error = null }
        binding.edtCode.doAfterTextChanged {
            binding.otpBoxes.setCode(it?.toString().orEmpty())
            binding.tvCodeError.isVisible = false
        }

        collectWhenStarted(viewModel.uiState) { render(it) }
        collectWhenStarted(viewModel.verifyState) { renderVerify(it) }
        collectWhenStarted(viewModel.resendSecondsLeft) { renderResend(it) }
    }

    private val backToEmail = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = viewModel.backToEmail()
    }

    private fun goBack() {
        if (backToEmail.isEnabled) viewModel.backToEmail() else findNavController().navigateUp()
    }

    /** Dòng đồng hồ = nút gửi lại: đang đếm ⇒ "Gửi lại mã sau N giây" (tắt); hết giờ ⇒ "Gửi lại mã". */
    private fun renderResend(secondsLeft: Int) {
        binding.btnResend.text = if (secondsLeft > 0) getString(R.string.au_resend_in, secondsLeft) else getString(R.string.forgot_resend)
        binding.btnResend.isEnabled = secondsLeft == 0 && viewModel.uiState.value !is UiState.Loading &&
            viewModel.verifyState.value.let { it !is UiState.Loading && it !is UiState.Success }
    }

    /** Bước nhập mã. Thành công thì MainActivity tự mở màn Đặt mật khẩu mới. */
    private fun renderVerify(state: UiState<Unit>) {
        val loading = state is UiState.Loading || state is UiState.Success
        binding.progressVerify.isVisible = loading
        binding.btnVerify.isEnabled = !loading
        renderResend(viewModel.resendSecondsLeft.value)
        binding.tvCodeError.isVisible = state is UiState.Error
        binding.tvCodeError.text = (state as? UiState.Error)?.message
    }

    private fun render(state: UiState<String>) {
        val loading = state is UiState.Loading
        binding.progressBar.isVisible = loading
        binding.btnSend.isEnabled = !loading
        renderResend(viewModel.resendSecondsLeft.value)
        binding.tilEmail.error = (state as? UiState.Error)?.message

        val sent = state is UiState.Success
        binding.groupForm.isVisible = !sent
        binding.groupSent.isVisible = sent
        backToEmail.isEnabled = sent
        binding.authBg.show(if (sent) AuthBackgroundLayouts.OTP else AuthBackgroundLayouts.FORGOT)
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
