package com.aistudymentor.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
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
    open fun enqueue() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        // APPEND_OR_REPLACE: đang chạy thì xếp thêm 1 lượt sau đó
        WorkManager.getInstance(context)
            .enqueueUniqueWork(AppConstants.Sync.WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** D8: unique work `sync` đang chạy (`WorkInfo.State.RUNNING`). `open` để test thay nguồn (test runner không khởi tạo WorkManager). */
    open fun observeRunning(): Flow<Boolean> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(AppConstants.Sync.WORK_NAME)
            .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }
}
