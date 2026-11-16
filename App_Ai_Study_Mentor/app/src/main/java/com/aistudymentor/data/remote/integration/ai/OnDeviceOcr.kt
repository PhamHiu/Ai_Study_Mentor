package com.aistudymentor.data.remote.integration.ai

import android.graphics.Bitmap
import android.util.Log
import com.aistudymentor.utils.TranslateLanguage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Đọc chữ trong ảnh ngay TRÊN MÁY (Google ML Kit Text Recognition, mô hình gói sẵn — chạy offline, không tốn lượt AI).
 * Có bộ đọc riêng cho chữ Latin, Trung, Nhật, Hàn; hệ chữ khác (Nga, Thái…) chưa hỗ trợ ⇒ trả rỗng để đưa ảnh cho AI.
 */
@Singleton
class OnDeviceOcr @Inject constructor() {

    private val latin by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val chinese by lazy { TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()) }
    private val japanese by lazy { TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build()) }
    private val korean by lazy { TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()) }

    private fun recognizerFor(ocr: TranslateLanguage.Ocr): TextRecognizer? = when (ocr) {
        TranslateLanguage.Ocr.LATIN -> latin
        TranslateLanguage.Ocr.CHINESE -> chinese
        TranslateLanguage.Ocr.JAPANESE -> japanese
        TranslateLanguage.Ocr.KOREAN -> korean
        TranslateLanguage.Ocr.NONE -> null
    }

    /** Chữ đọc được trong [bitmap] (mặc định hệ chữ Latin); lỗi / hệ chữ chưa hỗ trợ ⇒ chuỗi rỗng. */
    suspend fun readText(bitmap: Bitmap, ocr: TranslateLanguage.Ocr = TranslateLanguage.Ocr.LATIN): String {
        val recognizer = recognizerFor(ocr) ?: return ""
        return suspendCancellableCoroutine { cont ->
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { result -> if (cont.isActive) cont.resume(result.text) }
                .addOnFailureListener { e ->
                    Log.w(TAG, "ML Kit đọc chữ lỗi ($ocr): ${e.message}")
                    if (cont.isActive) cont.resume("")
                }
        }
    }

    companion object {
        private const val TAG = "OnDeviceOcr"

        /** Cần ít nhất chừng này CHỮ CÁI mới coi là ảnh có đề bài in (ảnh nhân vật / cảnh vật thường ít hơn nhiều). */
        const val MIN_LETTERS = 15
    }
}
