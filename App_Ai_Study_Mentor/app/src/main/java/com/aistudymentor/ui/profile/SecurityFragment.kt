package com.aistudymentor.ui.profile

import android.os.Bundle
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentSecurityBinding
import com.aistudymentor.ui.auth.render
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.showToast
import dagger.hilt.android.AndroidEntryPoint

/** Màn Bảo mật (prototype `m-security`): đổi mật khẩu · 2FA (đang phát triển). */
@AndroidEntryPoint
class SecurityFragment : Fragment(R.layout.fragment_security) {

    private val viewModel: SecurityViewModel by viewModels()
    private var _binding: FragmentSecurityBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentSecurityBinding.bind(view)

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.etNew.doAfterTextChanged { viewModel.onNewPasswordChanged(it?.toString().orEmpty()) }
        binding.btnUpdatePassword.setOnClickListener {
            viewModel.submit(
                current = binding.etCurrent.text?.toString().orEmpty(),
                new = binding.etNew.text?.toString().orEmpty(),
                confirm = binding.etConfirm.text?.toString().orEmpty()
            )
        }

        with(binding.row2fa) {
            ivIcon.setImageResource(R.drawable.ic_profile_shield)
            ivIcon.backgroundTintList = ContextCompat.getColorStateList(requireContext(), R.color.ok_soft)
            ivIcon.imageTintList = ContextCompat.getColorStateList(requireContext(), R.color.ok)
            tvTitle.setText(R.string.sec_2fa_title)
            tvSubtitle.setText(R.string.sec_2fa_desc)
            tvSubtitle.isVisible = true
            switchView.contentDescription = getString(R.string.sec_2fa_title)
            setupInDevelopmentSwitch(switchView)
        }

        collectWhenStarted(viewModel.strength) { strength ->
            binding.passwordMeter.render(strength, typed = !binding.etNew.text.isNullOrEmpty())
        }
        collectWhenStarted(viewModel.saving) { saving -> binding.btnUpdatePassword.isEnabled = !saving }
        collectWhenStarted(viewModel.events) { event ->
            when (event) {
                SecurityViewModel.Event.PasswordChanged -> {
                    showToast(getString(R.string.sec_password_updated))
                    binding.etCurrent.text = null
                    binding.etNew.text = null
                    binding.etConfirm.text = null
                }
                is SecurityViewModel.Event.Error -> showToast(event.message)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
