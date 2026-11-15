package com.aistudymentor.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Đồng bộ nền (06, Mục 8.2): dọn ⇒ cấu hình ⇒ FCM ⇒ hỏi AI ⇒ push ⇒ pull ⇒ kết thúc.
 * Khung rỗng — sẽ tiêm ISyncRepository, GetAiAnswerUseCase ở giai đoạn Đồng bộ.
 */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = Result.success()
}
