package com.aistudymentor.ui.profile

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.aistudymentor.BuildConfig
import com.aistudymentor.R
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.repository.NotificationPreferences
import com.aistudymentor.databinding.FragmentProfileBinding
import com.aistudymentor.databinding.ItemProfileRowBinding
import com.aistudymentor.databinding.ItemProfileSwitchBinding
import com.aistudymentor.ui.common.bindPullToRefresh
import com.aistudymentor.ui.common.showAvatar
import androidx.activity.result.PickVisualMediaRequest
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.showToast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import com.aistudymentor.utils.DateUtils
import com.aistudymentor.data.repository.sync.SyncStatus

/**
 * Tab Cá nhân (prototype `m-profile`): hồ sơ học tập (F03–F05), công tắc thông báo, avatar (bấm khung ảnh ⇒ chọn ảnh từ máy /
 * avatar phần thưởng / mặc định = ảnh mạng xã hội hoặc hình người), giao diện (F35, của D), đồng bộ (mở màn Đồng bộ), bảo mật (F42), phản hồi (F59), đăng xuất (F02).
 */
@AndroidEntryPoint
class ProfileFragment : Fragment(R.layout.fragment_profile) {

    private val viewModel: ProfileViewModel by viewModels()
    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

    /** Đã mở hộp xin quyền thông báo trong lần hiển thị này. */
    private var askedOnce = false

    /** Màu tô gốc của avatar phần thưởng trong layout. */
    private var avatarTint: android.content.res.ColorStateList? = null

    private val pickAvatarImage =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { viewModel.pickAvatar(it.toString()) } }

    /** Bỏ qua sự kiện công tắc do code gán lại trạng thái (không phải người dùng bấm). */
    private var bindingSwitches = false

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) showToast(getString(R.string.pf_permission_denied))
            renderNotifications(viewModel.notificationPreferences.value)
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentProfileBinding.bind(view)
        avatarTint = binding.imgAvatar.imageTintList
        bindPullToRefresh(binding.swipeRefresh)                             // vuốt xuống ⇒ đồng bộ
        setupStaticRows()

        collectWhenStarted(viewModel.avatarImage) { image ->
            binding.imgAvatar.showAvatar(image, (14 * resources.displayMetrics.density).toInt(), avatarTint)
        }
        binding.layoutAvatar.setOnClickListener { showAvatarMenu() }
        collectWhenStarted(viewModel.profile) { renderProfile(it) }
        collectWhenStarted(viewModel.notificationPreferences) { renderNotifications(it) }
        collectWhenStarted(viewModel.syncStatus) { renderSync(it) }
        collectWhenStarted(viewModel.events) { event ->
            when (event) {
                is ProfileViewModel.Event.ConfirmLogout -> confirmLogout(event.pendingCount)
                is ProfileViewModel.Event.Error -> {
                    renderNotifications(viewModel.notificationPreferences.value)
                    showToast(event.message)
                }
                ProfileViewModel.Event.RequestNotificationPermission -> requestNotificationPermission()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Người dùng có thể vừa bật / tắt quyền thông báo trong cài đặt máy.
        renderNotifications(viewModel.notificationPreferences.value)
    }

    private fun setupStaticRows() = with(binding) {
        val openSetup = { findNavController().navigate(R.id.action_profile_to_profileSetup) }
        btnEditProfile.setOnClickListener { openSetup() }
        rowLevel.setup(R.drawable.ic_profile_grad, R.string.pf_row_level, onClick = openSetup)
        rowSubjects.setup(R.drawable.ic_profile_book, R.string.pf_row_subjects, onClick = openSetup)
        rowStyle.setup(R.drawable.ic_profile_list, R.string.pf_row_style, onClick = openSetup)

        rowNotifyAll.setup(R.drawable.ic_profile_bell, R.string.pf_notify_all, R.color.sun_soft, R.color.sun_strong)
        rowNotifyAll.tvSubtitle.setText(R.string.pf_notify_all_desc)
        rowNotifyAll.tvSubtitle.isVisible = true
        rowNotifyAll.switchView.setOnCheckedChangeListener { _, checked ->
            if (!bindingSwitches) viewModel.setGlobalNotifications(checked, hasNotificationPermission())
        }
        tvNotifyBlocked.setOnClickListener { openAppNotificationSettings() }

        // Ứng dụng đang cố định giao diện sáng (AiStudyMentorApp) ⇒ bật được nhưng tự tắt lại + báo đang phát triển.
        rowDark.setup(R.drawable.ic_profile_moon, R.string.pf_dark, R.color.history_info_soft, R.color.history_info)
        rowDark.tvSubtitle.setText(R.string.pf_dark_unavailable)
        rowDark.tvSubtitle.isVisible = true
        setupInDevelopmentSwitch(rowDark.switchView)

        rowThemeAvatar.setup(R.drawable.ic_profile_trophy, R.string.pf_theme_avatar, R.color.coral_soft, R.color.coral_strong) {
            findNavController().navigate(R.id.rewardFragment)
        }
        rowThemeAvatar.tvSubtitle.setText(R.string.pf_theme_avatar_desc)
        rowThemeAvatar.tvSubtitle.isVisible = true
        rowSync.setup(R.drawable.ic_profile_sync, R.string.pf_sync) {
            findNavController().navigate(R.id.action_profile_to_sync)
        }
        btnBack.setOnClickListener { findNavController().navigateUp() }

        rowSecurity.setup(R.drawable.ic_profile_shield, R.string.pf_security, R.color.ok_soft, R.color.ok) {
            findNavController().navigate(R.id.action_profile_to_security)
        }
        rowFeedback.setup(R.drawable.ic_profile_msg, R.string.profile_open_feedback, R.color.history_info_soft, R.color.history_info) {
            findNavController().navigate(R.id.action_profile_to_feedback)
        }
        // Chưa có trang điều khoản chính thức ⇒ không mở link bịa, hiện "Đang cập nhật".
        rowTerms.setup(R.drawable.ic_profile_info, R.string.pf_terms)
        rowTerms.tvValue.setText(R.string.pf_terms_unavailable)
        rowTerms.ivChevron.isVisible = false
        rowTerms.root.isClickable = false

        btnLogout.setOnClickListener { viewModel.logout() }
        tvVersion.text = getString(R.string.pf_version, BuildConfig.VERSION_NAME)
    }

    private fun renderProfile(state: ProfileViewModel.ProfileState) = with(binding) {
        val profile = (state as? ProfileViewModel.ProfileState.Ready)?.profile
        tvProfileMissing.isVisible = state is ProfileViewModel.ProfileState.Missing
        tvName.text = when (state) {
            ProfileViewModel.ProfileState.Loading -> getString(R.string.pf_loading)
            ProfileViewModel.ProfileState.Missing -> getString(R.string.pf_no_name)
            is ProfileViewModel.ProfileState.Ready -> profile?.displayName?.takeIf { it.isNotBlank() } ?: getString(R.string.pf_no_name)
        }
        tvEmail.text = profile?.email.orEmpty()
        tvEmail.isVisible = !profile?.email.isNullOrBlank()

        layoutTags.isVisible = profile != null
        if (profile != null) {
            tvLevelTag.text = getString(R.string.pf_level_tag, profile.level)
            val level = educationLabel(profile.educationLevel)
            tvEducationTag.text = level.orEmpty()
            tvEducationTag.isVisible = level != null
        }
        rowLevel.tvValue.text = educationLabel(profile?.educationLevel) ?: getString(R.string.pf_not_set)
        rowSubjects.tvValue.text = subjectsSummary(profile)
        rowStyle.tvValue.text = styleLabel(profile?.explanationStyle) ?: getString(R.string.pf_not_set)
    }

    private fun renderNotifications(prefs: NotificationPreferences?) {
        val b = _binding ?: return
        val permitted = hasNotificationPermission()
        bindingSwitches = true
        b.rowNotifyAll.switchView.isEnabled = prefs != null
        b.rowNotifyAll.switchView.isChecked = prefs?.globalEnabled == true
        bindingSwitches = false
        b.tvNotifyBlocked.isVisible = prefs?.globalEnabled == true && !permitted
    }

    /** D8 + D6: "Đang đồng bộ…" / "Chờ 3 · Lỗi 1" / "Không có mục chờ" · dòng phụ: lỗi gần nhất · lần cuối · gợi ý thử lại. */
    private fun renderSync(status: SyncStatus?) {
        val b = _binding ?: return
        if (status == null) { b.rowSync.tvValue.text = ""; b.rowSync.tvSubtitle.isVisible = false; return }
        val t = SyncStatusFormat.of(status)
        b.rowSync.tvValue.text = getString(t.valueRes, *t.valueArgs.toTypedArray())
        val detail = listOfNotNull(
            t.errorRes?.let { getString(it) },
            t.lastSyncAt?.let { getString(R.string.pf_sync_last, DateUtils.formatVn(it)) },
            if (t.showRetry) getString(R.string.pf_sync_retry_hint) else null
        ).joinToString(" · ")
        b.rowSync.tvSubtitle.text = detail
        b.rowSync.tvSubtitle.isVisible = detail.isNotEmpty()
    }


    private fun educationLabel(code: String?): String? = when (code) {
        AppConstants.EducationLevel.THCS -> getString(R.string.pf_level_thcs)
        AppConstants.EducationLevel.THPT -> getString(R.string.pf_level_thpt)
        AppConstants.EducationLevel.DAIHOC -> getString(R.string.pf_level_daihoc)
        else -> null
    }

    private fun styleLabel(code: String?): String? = when (code) {
        AppConstants.ExplanationStyle.CONCISE -> getString(R.string.style_concise)
        AppConstants.ExplanationStyle.EXAMPLE -> getString(R.string.style_example)
        AppConstants.ExplanationStyle.STEP_BY_STEP -> getString(R.string.style_step_by_step)
        else -> null
    }

    /** "Toán, Vật lý +2" như prototype (2 môn đầu, còn lại đếm). */
    private fun subjectsSummary(profile: ProfileEntity?): String {
        val names = profile?.subjects.orEmpty().mapNotNull { SUBJECT_LABELS[it]?.let(::getString) }
        if (names.isEmpty()) return getString(R.string.pf_not_set)
        val head = names.take(2).joinToString(", ")
        return if (names.size > 2) getString(R.string.pf_subjects_more, head, names.size - 2) else head
    }

    private fun hasNotificationPermission(): Boolean =
        androidx.core.app.NotificationManagerCompat.from(requireContext()).areNotificationsEnabled()

    private fun requestNotificationPermission() {
        if (hasNotificationPermission()) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            openAppNotificationSettings()
            return
        }
        if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) || !askedOnce) {
            askedOnce = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            // Đã từ chối hẳn ⇒ hệ thống không hiện hộp xin quyền nữa, đưa tới cài đặt.
            openAppNotificationSettings()
        }
    }

    private fun openAppNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
        runCatching { startActivity(intent) }
    }

    /** Bấm khung ảnh đại diện: chọn ảnh từ máy · chọn avatar phần thưởng · dùng ảnh mặc định. */
    private fun showAvatarMenu() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.pf_avatar_menu_title)
            .setItems(arrayOf(
                getString(R.string.pf_avatar_pick_photo),
                getString(R.string.pf_avatar_pick_reward),
                getString(R.string.pf_avatar_use_default)
            )) { _, which ->
                when (which) {
                    0 -> pickAvatarImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    1 -> findNavController().navigate(R.id.rewardFragment)
                    else -> viewModel.useDefaultAvatar()
                }
            }
            .show()
    }

    /** Còn mục chưa sao lưu ⇒ hỏi lại trước khi đăng xuất (11, Mục 3.3). */
    private fun confirmLogout(pendingCount: Int) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.logout_pending_title)
            .setMessage(getString(R.string.logout_pending_message, pendingCount))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.logout_confirm) { _, _ -> viewModel.logout(force = true) }
            .show()
    }

    private fun ItemProfileRowBinding.setup(
        @DrawableRes icon: Int,
        @StringRes title: Int,
        @ColorRes iconBg: Int = R.color.teal_soft,
        @ColorRes iconTint: Int = R.color.teal_strong,
        onClick: (() -> Unit)? = null
    ) {
        ivIcon.setImageResource(icon)
        ivIcon.backgroundTintList = ContextCompat.getColorStateList(root.context, iconBg)
        ivIcon.imageTintList = ContextCompat.getColorStateList(root.context, iconTint)
        tvTitle.setText(title)
        root.setOnClickListener(onClick?.let { action -> View.OnClickListener { action() } })
    }

    private fun ItemProfileSwitchBinding.setup(
        @DrawableRes icon: Int,
        @StringRes title: Int,
        @ColorRes iconBg: Int,
        @ColorRes iconTint: Int
    ) {
        ivIcon.setImageResource(icon)
        ivIcon.backgroundTintList = ContextCompat.getColorStateList(root.context, iconBg)
        ivIcon.imageTintList = ContextCompat.getColorStateList(root.context, iconTint)
        tvTitle.setText(title)
        switchView.contentDescription = getString(title)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        val SUBJECT_LABELS = mapOf(
            AppConstants.Subject.MATH to R.string.subject_math, AppConstants.Subject.PHYSICS to R.string.subject_physics,
            AppConstants.Subject.CHEMISTRY to R.string.subject_chemistry, AppConstants.Subject.BIOLOGY to R.string.subject_biology,
            AppConstants.Subject.LITERATURE to R.string.subject_literature, AppConstants.Subject.ENGLISH to R.string.subject_english,
            AppConstants.Subject.HISTORY to R.string.subject_history, AppConstants.Subject.GEOGRAPHY to R.string.subject_geography,
            AppConstants.Subject.CIVICS to R.string.subject_civics, AppConstants.Subject.INFORMATICS to R.string.subject_informatics,
            AppConstants.Subject.TECHNOLOGY to R.string.subject_technology, AppConstants.Subject.OTHER to R.string.subject_other
        )
    }
}
