package com.aistudymentor.di

import com.aistudymentor.data.repository.INotificationPreferenceRepository
import com.aistudymentor.data.repository.NotificationPreferenceRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Binding riêng của phần Profile (tách khỏi `RepositoryModule` dùng chung). */
@Module
@InstallIn(SingletonComponent::class)
abstract class ProfileModule {
    @Binds
    abstract fun bindNotificationPreferenceRepository(
        impl: NotificationPreferenceRepositoryImpl
    ): INotificationPreferenceRepository
}
