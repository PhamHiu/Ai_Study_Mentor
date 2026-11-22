package com.aistudymentor.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.aistudymentor.utils.AppConstants
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Hẹn đồng bộ khi có mạng — chỉ Repository được gọi (luật A3). 06, Mục 8.1 */
@Singleton
open class SyncScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    open fun enqueue() = enqueue(SyncMode.FULL)

    /** Màn Đồng bộ: [SyncMode.PUSH] chỉ tải lên · [SyncMode.RESTORE] tải lại toàn bộ từ server. Chung unique work ⇒ mỗi lúc 1 lượt. */
    open fun enqueue(mode: SyncMode) = enqueue(mode, replacePending = mode != SyncMode.FULL)

    /**
     * [replacePending] = `true` (người dùng chủ động: nút, vuốt làm mới, mở app): REPLACE — bỏ lượt đang chờ backoff, chạy ngay;
     * nếu không, lượt mới phải xếp sau lượt lỗi đang chờ thử lại (backoff có thể tới 5 giờ).
     * `false` (tự động sau khi ghi): APPEND_OR_REPLACE — đang chạy thì xếp thêm 1 lượt sau đó.
     */
    open fun enqueue(mode: SyncMode, replacePending: Boolean) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInputData(workDataOf(SyncWorker.KEY_MODE to mode.name))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        val policy = if (replacePending) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE
        WorkManager.getInstance(context)
            .enqueueUniqueWork(AppConstants.Sync.WORK_NAME, policy, request)
    }

    /** D8: unique work `sync` đang chạy (`WorkInfo.State.RUNNING`). `open` để test thay nguồn (test runner không khởi tạo WorkManager). */
    open fun observeRunning(): Flow<Boolean> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(AppConstants.Sync.WORK_NAME)
            .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }
}
