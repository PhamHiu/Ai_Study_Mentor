package com.aistudymentor.ui.auth

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentRegisterBinding
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import dagger.hilt.android.AndroidEntryPoint

/** Màn Đăng ký (F01, F42 — prototype m-register). Chỉ hiển thị + chuyển thao tác cho [RegisterViewModel]. */
@AndroidEntryPoint
class RegisterFragment : Fragment(R.layout.fragment_register) {

    private val viewModel: RegisterViewModel by viewModels()
    private var _binding: FragmentRegisterBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentRegisterBinding.bind(view)

        binding.appBar.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.edtPassword.doAfterTextChanged { viewModel.onPasswordChanged(it?.toString().orEmpty()) }
        binding.btnRegister.setOnClickListener {
            viewModel.register(
                binding.edtName.text?.toString().orEmpty(),
                binding.edtEmail.text?.toString().orEmpty(),
                binding.edtPassword.text?.toString().orEmpty(),
                binding.edtConfirm.text?.toString().orEmpty(),
                binding.cbTerms.isChecked
            )
        }
        binding.btnBackToLogin.setOnClickListener { findNavController().navigate(R.id.action_register_to_login) }

        collectWhenStarted(viewModel.strength) { strength ->
            binding.passwordMeter.render(strength)
            binding.btnRegister.isEnabled = strength.isAcceptable && viewModel.uiState.value !is UiState.Loading
        }
        collectWhenStarted(viewModel.uiState) { render(it) }
    }

    private fun render(state: UiState<Boolean>) {
        val loading = state is UiState.Loading
        binding.progressBar.isVisible = loading
        binding.btnRegister.isEnabled = !loading && viewModel.strength.value.isAcceptable
        binding.tvError.isVisible = state is UiState.Error
        binding.tvError.text = (state as? UiState.Error)?.message

        val mustConfirm = state is UiState.Success && state.data
        binding.groupForm.isVisible = !mustConfirm
        binding.groupCheckEmail.isVisible = mustConfirm
        if (mustConfirm) {
            binding.tvCheckEmail.text = getString(R.string.register_check_email_body, binding.edtEmail.text?.toString()?.trim())
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
