package com.aistudymentor.ui.auth

import android.os.Bundle
import android.view.View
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

/** Đặt mật khẩu mới (F02). MainActivity mở màn này khi nhận liên kết đặt lại mật khẩu; lưu xong thì quay lại. */
@AndroidEntryPoint
class UpdatePasswordFragment : Fragment(R.layout.fragment_update_password) {

    private val viewModel: UpdatePasswordViewModel by viewModels()
    private var _binding: FragmentUpdatePasswordBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentUpdatePasswordBinding.bind(view)

        binding.appBar.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.edtPassword.doAfterTextChanged { viewModel.onPasswordChanged(it?.toString().orEmpty()) }
        binding.btnSave.setOnClickListener {
            viewModel.save(binding.edtPassword.text?.toString().orEmpty(), binding.edtConfirm.text?.toString().orEmpty())
        }

        collectWhenStarted(viewModel.strength) { strength ->
            binding.passwordMeter.render(strength)
            binding.btnSave.isEnabled = strength.isAcceptable && viewModel.uiState.value !is UiState.Loading
        }
        collectWhenStarted(viewModel.uiState) { render(it) }
    }

    private fun render(state: UiState<Unit>) {
        val loading = state is UiState.Loading
        binding.progressBar.isVisible = loading
        binding.btnSave.isEnabled = !loading && viewModel.strength.value.isAcceptable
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
