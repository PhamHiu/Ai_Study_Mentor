package com.aistudymentor.usecase.notification

import com.aistudymentor.data.repository.INotificationRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Số thông báo chưa đọc — chấm đỏ trên chuông ở Home. */
class ObserveUnreadNotificationCountUseCase @Inject constructor(private val repository: INotificationRepository) {
    operator fun invoke(): Flow<Int> = repository.observeUnreadCount()
}
