package com.aistudymentor.fakedata

import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.di.DebugAuth
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Gắn đăng nhập giả vào chỗ trống [DebugAuth] của `di/AuthModule` (chỉ bản debug).
 * Có dùng hay không do `USE_FAKE_DATA` trong local.properties quyết định — không phải sửa code.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class FakeDataModule {
    @Binds
    @DebugAuth
    abstract fun bindFakeLogin(impl: FakeLoginAuthRepository): IAuthRepository
}
