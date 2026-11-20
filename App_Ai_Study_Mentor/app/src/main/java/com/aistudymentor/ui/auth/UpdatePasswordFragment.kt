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
import com.aistudymentor.databinding.FragmentUpdatePasswordBinding
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.showToast
import dagger.hilt.android.AndroidEntryPoint

/**
 * Đặt mật khẩu mới (F02 — prototype v4.3 m-newpw). MainActivity mở màn này sau khi xác nhận OTP / mở liên kết
 * đặt lại mật khẩu; lưu xong thì quay lại (navigateUp). Nút lưu chỉ bật khi đủ mạnh VÀ hai ô khớp.
 */
@AndroidEntryPoint
class UpdatePasswordFragment : Fragment(R.layout.fragment_update_password) {

    private val viewModel: UpdatePasswordViewModel by viewModels()
    private var _binding: FragmentUpdatePasswordBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentUpdatePasswordBinding.bind(view)

        binding.authBg.show(AuthBackgroundLayouts.NEW_PASSWORD)
        binding.appBar.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.edtPassword.doAfterTextChanged {
            viewModel.onPasswordChanged(it?.toString().orEmpty())
            renderMeter()          // vẽ lại cả khi điểm không đổi để hiện nhãn mức
        }
        binding.edtConfirm.doAfterTextChanged { viewModel.onConfirmChanged(it?.toString().orEmpty()) }
        binding.btnSave.setOnClickListener {
            viewModel.save(binding.edtPassword.text?.toString().orEmpty(), binding.edtConfirm.text?.toString().orEmpty())
        }

        collectWhenStarted(viewModel.email) { email ->
            binding.tvSubtitle.text = HtmlCompat.fromHtml(
                getString(R.string.au_newpw_subtitle, email?.let { "<b>${it.htmlEncode()}</b>" } ?: getString(R.string.au_newpw_your_account)),
                HtmlCompat.FROM_HTML_MODE_LEGACY
            )
        }
        collectWhenStarted(viewModel.strength) { renderMeter() }
        collectWhenStarted(viewModel.mismatch) { mismatch ->
            binding.tilConfirm.error = if (mismatch) getString(R.string.au_newpw_mismatch) else null
        }
        collectWhenStarted(viewModel.canSave) { renderSaveButton() }
        collectWhenStarted(viewModel.uiState) { render(it) }
    }

    private fun renderMeter() =
        binding.passwordMeter.render(viewModel.strength.value, typed = !binding.edtPassword.text.isNullOrEmpty())

    private fun renderSaveButton() {
        binding.btnSave.isEnabled = viewModel.canSave.value && viewModel.uiState.value !is UiState.Loading
    }

    private fun render(state: UiState<Unit>) {
        binding.progressBar.isVisible = state is UiState.Loading
        renderSaveButton()
        binding.tvError.isVisible = state is UiState.Error
        binding.tvError.text = (state as? UiState.Error)?.message
        if (state is UiState.Success) {
            showToast(getString(R.string.update_password_done))
            findNavController().navigateUp()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
