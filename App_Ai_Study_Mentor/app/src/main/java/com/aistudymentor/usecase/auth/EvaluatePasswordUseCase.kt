package com.aistudymentor.usecase.auth

import com.aistudymentor.utils.PasswordValidator
import javax.inject.Inject

/** Độ mạnh mật khẩu theo thời gian thực cho thanh 4 vạch (F42). */
class EvaluatePasswordUseCase @Inject constructor() {
    operator fun invoke(password: String): PasswordValidator.Strength = PasswordValidator.evaluate(password)
}
