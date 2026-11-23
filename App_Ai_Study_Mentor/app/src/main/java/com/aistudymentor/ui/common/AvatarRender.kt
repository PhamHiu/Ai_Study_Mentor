package com.aistudymentor.ui.common

import android.content.res.ColorStateList
import android.widget.ImageView
import androidx.core.content.ContextCompat
import coil3.load
import coil3.request.transformations
import coil3.transform.CircleCropTransformation
import com.aistudymentor.R
import com.aistudymentor.ui.gamification.drawableRes
import com.aistudymentor.usecase.profile.AvatarImage
import java.io.File

/**
 * Vẽ [AvatarImage] vào khung tròn (Home, Cá nhân). Nền tròn của khung là `background` sẵn có của [ImageView].
 * - Ảnh (tự chọn / mạng xã hội): lấp đầy, cắt tròn, không tô màu; tải lỗi ⇒ về hình người mặc định.
 * - Avatar phần thưởng: icon có lề [iconPaddingPx], tô [iconTint] như trước.
 * - Mặc định: hình người TRẮNG trên nền xanh ngọc.
 */
fun ImageView.showAvatar(image: AvatarImage, iconPaddingPx: Int, iconTint: ColorStateList?) {
    when (image) {
        is AvatarImage.Custom -> showPhoto(File(image.path), iconPaddingPx)
        is AvatarImage.Photo -> showPhoto(image.url, iconPaddingPx)
        is AvatarImage.Reward -> showIcon(image.avatar.drawableRes, iconPaddingPx, iconTint, defaultLook = false)
        AvatarImage.Default -> showDefaultAvatar(iconPaddingPx)
    }
}

private fun ImageView.showPhoto(data: Any, iconPaddingPx: Int) {
    setPadding(0, 0, 0, 0)
    imageTintList = null
    backgroundTintList = null
    load(data) {
        transformations(CircleCropTransformation())
        listener(onError = { _, _ -> showDefaultAvatar(iconPaddingPx) })
    }
}

private fun ImageView.showDefaultAvatar(iconPaddingPx: Int) = showIcon(
    R.drawable.ic_user, iconPaddingPx, ColorStateList.valueOf(ContextCompat.getColor(context, android.R.color.white)), defaultLook = true
)

private fun ImageView.showIcon(drawable: Int, paddingPx: Int, tint: ColorStateList?, defaultLook: Boolean) {
    setPadding(paddingPx, paddingPx, paddingPx, paddingPx)
    imageTintList = tint
    backgroundTintList = if (defaultLook) ColorStateList.valueOf(ContextCompat.getColor(context, R.color.teal)) else null
    load(drawable)                                                          // qua Coil ⇒ hủy lượt tải ảnh trước (nếu có)
}
