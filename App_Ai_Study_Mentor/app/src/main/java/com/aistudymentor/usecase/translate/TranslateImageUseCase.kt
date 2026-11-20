package com.aistudymentor.usecase.translate

import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.data.repository.TranslationOutput
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.TranslateLanguage
import javax.inject.Inject

/**
 * Dịch thuật hai chiều Việt ⇄ ngoại ngữ, từ ảnh (chụp / chọn) hoặc văn bản gõ tay.
 * Ảnh: (1) ML Kit đọc chữ trên máy theo hệ chữ của ngôn ngữ nguồn (miễn phí, offline); đủ chữ ⇒ dịch văn bản bằng AI
 * (dự phòng ML Kit Translate). (2) Ít chữ / viết tay / hệ chữ chưa hỗ trợ (Nga, Thái…) ⇒ nhờ AI nhìn thẳng ảnh để đọc + dịch.
 */
class TranslateImageUseCase @Inject constructor(
    private val aiRepository: IAiRepository
) {
    suspend fun fromImage(
        imagePath: String,
        from: TranslateLanguage,
        to: TranslateLanguage,
        onStep: (Step) -> Unit = {}
    ): AppResult<TranslationOutput> {
        onStep(Step.READING)
        val text = aiRepository.recognizeText(imagePath, from.ocr)
        val letters = text.count { it.isLetter() }
        onStep(Step.TRANSLATING)
        if (letters >= MIN_LETTERS) {
            val result = aiRepository.translateText(text, from, to)
            if (result is AppResult.Success) return result
            // Dịch văn bản thất bại hẳn (AI + máy) ⇒ thử nhờ AI nhìn ảnh lần cuối.
            val viaImage = aiRepository.translateImage(imagePath, from, to)
            return if (viaImage is AppResult.Success) viaImage else result
        }
        return aiRepository.translateImage(imagePath, from, to)
    }

    suspend fun fromText(
        text: String,
        from: TranslateLanguage,
        to: TranslateLanguage,
        onStep: (Step) -> Unit = {}
    ): AppResult<TranslationOutput> {
        onStep(Step.TRANSLATING)
        return aiRepository.translateText(text, from, to)
    }

    enum class Step { READING, TRANSLATING }

    private companion object { const val MIN_LETTERS = 4 }
}
