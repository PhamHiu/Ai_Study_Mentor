package com.aistudymentor.utils

/** Mọi kết quả gọi mạng trả về AppResult, không ném exception lên ViewModel (luật A5) */
sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(val code: String, val message: String, val httpStatus: Int? = null) : AppResult<Nothing>
}
