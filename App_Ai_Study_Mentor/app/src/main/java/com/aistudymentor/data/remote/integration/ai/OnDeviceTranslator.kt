package com.aistudymentor.data.remote.integration.ai

import android.util.Log
import com.aistudymentor.utils.TranslateLanguage
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage as MlLang
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Dịch TRÊN MÁY bằng ML Kit Translate — phương án dự phòng khi AI hết lượt / lỗi. Lần đầu mỗi ngôn ngữ cần tải gói
 * (~30 MB) qua mạng; sau đó dùng offline. Không có gói và không có mạng ⇒ trả `null`.
 */
@Singleton
class OnDeviceTranslator @Inject constructor() {

    suspend fun translate(text: String, from: TranslateLanguage, to: TranslateLanguage): String? {
        val src = MlLang.fromLanguageTag(from.code) ?: return null
        val dst = MlLang.fromLanguageTag(to.code) ?: return null
        val translator = Translation.getClient(
            TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(dst).build()
        )
        return try {
            val ready = suspendCancellableCoroutine { cont ->
                translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
                    .addOnSuccessListener { if (cont.isActive) cont.resume(true) }
                    .addOnFailureListener { e ->
                        Log.w(TAG, "Không tải được gói dịch ${from.code}→${to.code}: ${e.message}")
                        if (cont.isActive) cont.resume(false)
                    }
            }
            if (!ready) return null
            suspendCancellableCoroutine { cont ->
                translator.translate(text)
                    .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                    .addOnFailureListener { e ->
                        Log.w(TAG, "ML Kit dịch lỗi: ${e.message}")
                        if (cont.isActive) cont.resume(null)
                    }
            }
        } finally {
            translator.close()
        }
    }

    private companion object {
        const val TAG = "OnDeviceTranslator"
    }
}
