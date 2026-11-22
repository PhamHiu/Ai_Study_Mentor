package com.aistudymentor.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.SecureStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Xem [ICustomAvatarRepository]. Tệp: `files/avatars/<uid>_<thời điểm>.jpg` (tên đổi mỗi lần ⇒ Coil không dùng ảnh cũ trong cache). */
@Singleton
class CustomAvatarRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storage: SecureStorage
) : ICustomAvatarRepository {

    /** Bản đã đọc của từng user ⇒ đổi ảnh thì Home / Cá nhân cập nhật ngay. */
    private val cache = MutableStateFlow<Map<String, String?>>(emptyMap())

    override fun observe(userUid: String): Flow<String?> =
        cache.onStart { ensureLoaded(userUid) }.map { it[userUid] }.distinctUntilChanged()

    override suspend fun save(userUid: String, uri: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val bitmap = decodeScaled(Uri.parse(uri)) ?: return@withContext unreadable()
            val dir = File(context.filesDir, DIR).apply { mkdirs() }
            val file = File(dir, "${userUid}_${System.currentTimeMillis()}.jpg")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            val old = current(userUid)
            check(storage.putStringCommitted(KEY_PREFIX + userUid, file.absolutePath)) { "Không lưu được lựa chọn ảnh" }
            if (old != null && old != file.absolutePath) File(old).delete()
            cache.update { it + (userUid to file.absolutePath) }
            AppResult.Success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            unreadable()
        }
    }

    override suspend fun clear(userUid: String) = withContext(Dispatchers.IO) {
        current(userUid)?.let { File(it).delete() }
        storage.remove(KEY_PREFIX + userUid)
        cache.update { it + (userUid to null) }
    }

    private suspend fun ensureLoaded(userUid: String) {
        if (userUid in cache.value) return
        val path = withContext(Dispatchers.IO) { current(userUid) }
        cache.update { if (userUid in it) it else it + (userUid to path) }
    }

    /** Đường dẫn đã lưu, bỏ qua nếu tệp không còn (bị xóa dữ liệu app). */
    private fun current(userUid: String): String? =
        storage.getString(KEY_PREFIX + userUid)?.takeIf { File(it).isFile }

    /** Giải mã với cạnh dài ≤ [MAX_SIDE] (tiết kiệm bộ nhớ) rồi xoay theo EXIF (ảnh chụp dọc). */
    private fun decodeScaled(uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // inJustDecodeBounds ⇒ decodeStream luôn trả null, chỉ điền outWidth / outHeight
        (resolver.openInputStream(uri) ?: return null).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val degrees = runCatching {
            resolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }
        }.getOrNull() ?: 0f
        if (degrees == 0f) return decoded
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(degrees) }, true)
    }

    private fun unreadable() = AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Không đọc được ảnh. Hãy chọn ảnh khác.")

    private companion object {
        const val DIR = "avatars"
        const val KEY_PREFIX = "pref.avatar.custom."
        const val MAX_SIDE = 512
        const val JPEG_QUALITY = 85
    }
}
