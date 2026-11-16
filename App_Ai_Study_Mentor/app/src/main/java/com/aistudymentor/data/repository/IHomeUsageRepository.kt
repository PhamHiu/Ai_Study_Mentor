package com.aistudymentor.data.repository

import kotlinx.coroutines.flow.Flow

data class HomeUsage(val chatUsed: Int, val chatLimit: Int, val gameUsed: Int, val gameLimit: Int)

/** Đếm request thành công như cổng quota của B, không đếm số game đang còn trong thư viện. */
interface IHomeUsageRepository {
    fun observeUsage(fromMillis: Long, untilMillis: Long): Flow<HomeUsage>
}
