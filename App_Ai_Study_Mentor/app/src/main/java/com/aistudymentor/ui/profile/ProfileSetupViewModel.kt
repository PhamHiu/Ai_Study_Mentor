package com.aistudymentor.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.usecase.profile.LoadSetupProfileUseCase
import com.aistudymentor.usecase.profile.SaveProfileUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Màn Thiết lập hồ sơ (F03–F05; 06, Mục 7.1) — wizard 3 bước theo prototype v4.3 m-setup:
 * 0 = cấp học (bắt buộc) · 1 = môn quan tâm (≥ 1) · 2 = phong cách giải thích.
 * Không có ô tên hiển thị (chủ dự án bỏ): lưu giữ nguyên tên đã có trong hồ sơ (điền sẵn qua [prefill]).
 * Dùng cho lần đầu đăng nhập và khi sửa hồ sơ (điền sẵn ⇒ nhảy tới bước nào cũng được vì các bước trước đã đủ).
 * Lần đầu: lưu xong ⇒ hồ sơ có cấp học ⇒ MainViewModel tự chuyển sang Home.
 */
@HiltViewModel
class ProfileSetupViewModel @Inject constructor(
    private val loadSetupProfile: LoadSetupProfileUseCase,
    private val saveProfileUseCase: SaveProfileUseCase
) : ViewModel() {

    /** Lựa chọn đang có trên form (chưa lưu). */
    data class Form(
        val displayName: String = "",
        val level: String? = null,
        val subjects: Set<String> = emptySet(),
        val style: String? = null
    )

    /** Hồ sơ hiện tại để điền sẵn form khi sửa. */
    enum class LoadState { LOADING, READY, FAILED }

    private val _loadState = MutableStateFlow(LoadState.LOADING)
    val loadState = _loadState.asStateFlow()

    private val _form = MutableStateFlow(Form())
    val form: StateFlow<Form> = _form.asStateFlow()

    private val _step = MutableStateFlow(0)
    /** Bước đang hiện (0..[LAST_STEP]). */
    val step: StateFlow<Int> = _step.asStateFlow()

    private val _uiState = MutableStateFlow<UiState<Unit>>(UiState.Idle)
    val uiState: StateFlow<UiState<Unit>> = _uiState.asStateFlow()

    private var prefilled = false

    init { loadProfile() }

    fun retryLoad() {
        if (_loadState.value == LoadState.FAILED) loadProfile()
    }

    private fun loadProfile() {
        _loadState.value = LoadState.LOADING
        viewModelScope.launch {
            try {
                prefill(loadSetupProfile())
                _loadState.value = LoadState.READY
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                _loadState.value = LoadState.FAILED
            }
        }
    }

    /** Điền sẵn form từ hồ sơ đã có (chỉ 1 lần). */
    fun prefill(profile: ProfileEntity) {
        if (prefilled) return
        prefilled = true
        _form.value = Form(
            displayName = profile.displayName.orEmpty(),
            level = profile.educationLevel,
            subjects = profile.subjects.toSet(),
            style = profile.explanationStyle
        )
    }

    fun selectLevel(level: String) = _form.update { it.copy(level = level) }
    fun toggleSubject(subject: String) = _form.update {
        it.copy(subjects = if (subject in it.subjects) it.subjects - subject else it.subjects + subject)
    }
    fun selectStyle(style: String) = _form.update { it.copy(style = style) }

    /** Bước [step] đã đủ thông tin để đi tiếp chưa. */
    fun isStepComplete(step: Int, form: Form = _form.value): Boolean = when (step) {
        0 -> form.level != null
        1 -> form.subjects.isNotEmpty()
        else -> true
    }

    /** Nhảy tới bước [target] — chỉ khi mọi bước trước đó đã đủ (lần đầu ⇒ tuần tự; sửa hồ sơ ⇒ tự do). */
    fun goTo(target: Int) {
        if (target !in 0..LAST_STEP) return
        if ((0 until target).all { isStepComplete(it) }) _step.value = target
    }

    fun next() = goTo(_step.value + 1)

    /** Lùi 1 bước. @return `false` nếu đang ở bước đầu (Fragment tự rời màn). */
    fun prev(): Boolean {
        if (_step.value == 0) return false
        _step.value -= 1
        return true
    }

    /** Bấm "Bắt đầu học" ở bước cuối: lưu như cũ qua [save]. */
    fun finish() {
        val f = _form.value
        save(f.displayName, f.level, f.subjects.toList(), f.style)
    }

    /** Lưu hồ sơ (logic cũ, không đổi). */
    fun save(displayName: String, educationLevel: String?, subjects: List<String>, explanationStyle: String?) {
        if (_uiState.value is UiState.Loading) return
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            _uiState.value = when (val result = saveProfileUseCase(displayName, educationLevel, subjects, explanationStyle)) {
                is AppResult.Success -> UiState.Success(Unit)
                is AppResult.Error -> UiState.Error(result.message)
            }
        }
    }

    companion object {
        const val LAST_STEP = 2
    }
}
