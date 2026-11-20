package com.aistudymentor.ui.translate

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentTranslateBinding
import com.aistudymentor.usecase.translate.TranslateImageUseCase
import com.aistudymentor.utils.TranslateLanguage
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Dịch thuật: bấm "Chụp ảnh" (lần đầu hỏi quyền Máy ảnh) hoặc "Chọn từ thư viện" (bộ chọn ảnh của hệ thống, không cần cấp quyền
 * đọc toàn bộ ảnh) ⇒ đọc chữ trên máy ⇒ dịch sang tiếng Anh.
 */
@AndroidEntryPoint
class TranslateFragment : Fragment(R.layout.fragment_translate) {

    private val viewModel: TranslateViewModel by viewModels()
    private var _binding: FragmentTranslateBinding? = null
    private val binding get() = _binding!!
    private var pendingCameraFile: File? = null

    private val requestCameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else toast(getString(R.string.translate_camera_denied))
    }

    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = pendingCameraFile
        if (ok && file != null && file.exists()) viewModel.translateImage(file.absolutePath)
    }

    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) importAndTranslate(uri)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentTranslateBinding.bind(view)

        binding.btnTranslateBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnTranslateCamera.setOnClickListener { checkCameraPermissionThenLaunch() }
        binding.btnTranslateGallery.setOnClickListener {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        binding.btnLangFrom.setOnClickListener { onLangChipClicked(isFromChip = true) }
        binding.btnLangTo.setOnClickListener { onLangChipClicked(isFromChip = false) }
        binding.btnLangSwap.setOnClickListener {
            // Đảo chiều ngôn ngữ ⇒ lấy BẢN DỊCH hiện có làm nguồn mới rồi TỰ DỊCH LẠI ngay (nếu chưa có thì dùng chữ trong ô nhập).
            val prevResult = binding.tvTranslateEnglish.text?.toString()?.trim().orEmpty()
            viewModel.swap()
            val newSource = prevResult.ifBlank { binding.edtTranslateInput.text?.toString()?.trim().orEmpty() }
            if (newSource.isNotBlank()) {
                binding.edtTranslateInput.setText(newSource)
                viewModel.translateText(newSource)
            }
        }
        binding.btnTranslateText.setOnClickListener {
            val text = binding.edtTranslateInput.text?.toString().orEmpty().trim()
            if (text.isBlank()) toast(getString(R.string.translate_empty_input)) else viewModel.translateText(text)
        }
        binding.btnTranslateCopy.setOnClickListener {
            val text = binding.tvTranslateEnglish.text?.toString().orEmpty()
            if (text.isNotBlank()) {
                val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("translation", text))
                toast(getString(R.string.translate_copied))
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.imagePath.collect { renderPreview(it) } }
                launch { viewModel.foreign.collect { renderLanguages() } }
                launch { viewModel.toVietnamese.collect { renderLanguages() } }
                launch { viewModel.state.collect { render(it) } }
            }
        }
    }

    /** Hiện tên hai đầu ngôn ngữ + nhãn khung kết quả theo chiều dịch hiện tại. */
    private fun renderLanguages() {
        binding.btnLangFrom.text = viewModel.from.viName
        binding.btnLangTo.text = viewModel.to.viName
        binding.tvTranslateTargetLabel.text = viewModel.to.viName.uppercase()
    }

    /** Bấm ô ngoại ngữ ⇒ chọn ngôn ngữ khác; bấm ô tiếng Việt ⇒ đảo chiều (tiếng Việt luôn ở một đầu). */
    private fun onLangChipClicked(isFromChip: Boolean) {
        val chipIsVietnamese = (isFromChip && viewModel.from == TranslateLanguage.VIETNAMESE) ||
            (!isFromChip && viewModel.to == TranslateLanguage.VIETNAMESE)
        if (chipIsVietnamese) {
            viewModel.swap()
            return
        }
        val langs = TranslateLanguage.FOREIGN
        val labels = langs.map { "${it.viName} · ${it.nativeName}" }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.translate_pick_lang)
            .setSingleChoiceItems(labels, langs.indexOf(viewModel.foreign.value)) { dialog, which ->
                viewModel.setForeign(langs[which])
                dialog.dismiss()
            }
            .show()
    }

    /** Lần đầu: hệ thống hỏi cho phép dùng Máy ảnh; đã cấp rồi thì mở camera luôn. */
    private fun checkCameraPermissionThenLaunch() {
        val granted = ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) launchCamera() else requestCameraPermission.launch(Manifest.permission.CAMERA)
    }

    private fun launchCamera() {
        try {
            val dir = File(requireContext().filesDir, "attachments").apply { mkdirs() }
            val photo = File(dir, "translate_${System.currentTimeMillis()}.jpg")
            pendingCameraFile = photo
            val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", photo)
            takePicture.launch(uri)
        } catch (e: Exception) {
            toast("Không thể mở Máy ảnh: ${e.message}")
        }
    }

    /** Chép ảnh chọn từ thư viện vào bộ nhớ riêng của app rồi dịch (ML Kit đọc từ đường dẫn tệp). */
    private fun importAndTranslate(uri: Uri) {
        viewLifecycleOwner.lifecycleScope.launch {
            val path = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(requireContext().filesDir, "attachments").apply { mkdirs() }
                    val dest = File(dir, "translate_${System.currentTimeMillis()}.jpg")
                    requireContext().contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(dest).use { out -> input.copyTo(out) }
                    }
                    dest.takeIf { it.exists() && it.length() > 0 }?.absolutePath
                }.getOrNull()
            }
            if (path != null) viewModel.translateImage(path) else toast("Không đọc được ảnh đã chọn")
        }
    }

    private fun renderPreview(path: String?) {
        val iv = binding.ivTranslatePreview
        if (path == null) {
            iv.isVisible = false
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeFile(path, opts)
            }
            if (_binding != null && bmp != null) {
                iv.setImageBitmap(bmp)
                iv.isVisible = true
            }
        }
    }

    private fun render(state: TranslateUiState) {
        binding.layoutTranslateWorking.isVisible = state is TranslateUiState.Working
        binding.tvTranslateError.isVisible = state is TranslateUiState.Failed
        binding.layoutTranslateResult.isVisible = state is TranslateUiState.Done
        when (state) {
            is TranslateUiState.Working -> binding.tvTranslateWorking.setText(
                if (state.step == TranslateImageUseCase.Step.READING) R.string.translate_reading else R.string.translate_translating
            )
            is TranslateUiState.Failed -> binding.tvTranslateError.text = state.message
            is TranslateUiState.Done -> {
                binding.layoutTranslateOriginal.isVisible = state.output.original.isNotBlank()
                binding.tvTranslateOriginal.text = state.output.original
                binding.tvTranslateEnglish.text = state.output.translated
                // Chữ đọc từ ảnh đưa vào ô nhập để sửa lỗi nhận dạng rồi bấm Dịch lại.
                if (state.output.original.isNotBlank() && binding.edtTranslateInput.text.isNullOrBlank()) {
                    binding.edtTranslateInput.setText(state.output.original)
                }
                binding.tvTranslateNote.isVisible = state.output.onDevice
            }
            TranslateUiState.Idle -> Unit
        }
    }

    private fun toast(msg: String) = Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
