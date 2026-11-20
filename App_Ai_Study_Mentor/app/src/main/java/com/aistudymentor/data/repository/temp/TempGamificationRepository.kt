package com.aistudymentor.data.repository.temp

import com.aistudymentor.data.repository.GamificationRepositoryImpl
import com.aistudymentor.data.repository.IGamificationRepository
import javax.inject.Inject

/** Tương thích tên tạm của C; binding chính đã chuyển sang repository thật của D. */
@Deprecated("Dùng IGamificationRepository được Hilt cấp từ GamificationRepositoryImpl")
class TempGamificationRepository @Inject constructor(
    repository: GamificationRepositoryImpl
) : IGamificationRepository by repository
