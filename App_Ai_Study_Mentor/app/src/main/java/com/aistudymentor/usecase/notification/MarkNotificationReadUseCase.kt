package com.aistudymentor.usecase.notification

import com.aistudymentor.data.repository.INotificationRepository
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/** Người dùng mở 1 thông báo ⇒ đã đọc (D2, đồng bộ lên server qua Outbox). */
class MarkNotificationReadUseCase @Inject constructor(private val repository: INotificationRepository) {
    suspend operator fun invoke(uid: String): AppResult<Unit> = repository.markRead(uid)
}
