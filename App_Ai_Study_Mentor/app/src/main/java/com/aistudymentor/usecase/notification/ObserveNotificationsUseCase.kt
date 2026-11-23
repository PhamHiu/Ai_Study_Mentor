package com.aistudymentor.usecase.notification

import com.aistudymentor.data.local.entity.NotificationEntity
import com.aistudymentor.data.repository.INotificationRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Danh sách thông báo (mới nhất trước) cho màn Thông báo. */
class ObserveNotificationsUseCase @Inject constructor(private val repository: INotificationRepository) {
    operator fun invoke(): Flow<List<NotificationEntity>> = repository.observeNotifications()
}
