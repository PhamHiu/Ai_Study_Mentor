package com.aistudymentor.data.remote.integration.storage

import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/** Upload tệp đính kèm — tách interface để `SyncRepositoryImpl` test được không cần Supabase thật. */
interface AttachmentStorage {
    /** Ghi [bytes] vào [path] (`<authUid>/<uid>.<đuôi>`), có sẵn thì ghi đè (`upsert`). */
    suspend fun upload(path: String, bytes: ByteArray, contentType: String): AppResult<Unit>
}

/**
 * Supabase Storage, bucket riêng tư `attachments` (11 Mục 3.8 D7b): policy chỉ cho `authenticated` đọc / ghi thư mục
 * `(storage.foldername(name))[1] = auth.uid()` ⇒ đường dẫn PHẢI bắt đầu bằng `authUid`. Chỉ Repository dùng (A3, A6).
 */
@Singleton
class StorageClient @Inject constructor(private val supabase: SupabaseClient) : AttachmentStorage {
    override suspend fun upload(path: String, bytes: ByteArray, contentType: String): AppResult<Unit> = try {
        supabase.storage.from(BUCKET).upload(path, bytes) {
            upsert = true
            this.contentType = ContentType.parse(contentType)
        }
        AppResult.Success(Unit)
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: HttpRequestException) {
        AppResult.Error(AppConstants.ErrorCode.NETWORK, "Không có kết nối mạng")
    } catch (e: Exception) {
        AppResult.Error(AppConstants.ErrorCode.SERVER_ERROR, "Tải tệp lên thất bại")
    }

    companion object { const val BUCKET = "attachments" }
}
