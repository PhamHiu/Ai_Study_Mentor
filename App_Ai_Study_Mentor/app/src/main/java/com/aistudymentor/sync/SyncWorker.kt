package com.aistudymentor.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

/**
 * Đồng bộ nền (06, Mục 8.2 · 11, Mục 2.5): dọn ⇒ cấu hình ⇒ FCM ⇒ hỏi AI ⇒ push ⇒ pull ⇒ kết thúc.
 * Toàn bộ việc nằm ở [SyncRunner] (test được không cần WorkManager); Worker chỉ đổi kết quả sang [Result].
 */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val runner: SyncRunner
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val mode = inputData.getString(KEY_MODE)?.let { runCatching { SyncMode.valueOf(it) }.getOrNull() } ?: SyncMode.FULL
        when (runner.run(mode)) {
            SyncRunResult.SUCCESS -> Result.success()
            SyncRunResult.RETRY -> Result.retry()                           // backoff 30 giây, tăng dần (SyncScheduler)
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Exception) {
        Result.retry()
    }

    companion object {
        const val KEY_MODE = "mode"
    }
}
