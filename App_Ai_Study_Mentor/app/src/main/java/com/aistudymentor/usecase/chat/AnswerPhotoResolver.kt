package com.aistudymentor.usecase.chat

import com.aistudymentor.data.remote.integration.ai.WikimediaPhotoClient
import com.aistudymentor.utils.PhotoTag
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Đổi các yêu cầu `<photo>từ khóa | chú thích</photo>` AI viết thành ảnh thật trên Wikimedia Commons trước khi lưu câu trả lời.
 * Tìm song song mọi ảnh (tối đa [MAX_PHOTOS]), thay ĐÚNG CHỖ AI đặt thẻ để ảnh nằm cạnh đoạn nó minh họa.
 * Ảnh nào tìm không ra / lỗi mạng ⇒ bỏ thẻ đó, phần chữ vẫn đủ. Hai mốc ra cùng một ảnh ⇒ chỉ giữ lần đầu.
 */
class AnswerPhotoResolver @Inject constructor(
    private val photos: WikimediaPhotoClient
) {
    suspend fun resolve(answer: String): String {
        val requests = PhotoTag.requests(answer)
        if (requests.isEmpty()) return answer
        val wanted = requests.take(MAX_PHOTOS)
        val cards = coroutineScope {
            wanted.map { req ->
                async { req to withTimeoutOrNull(SEARCH_TIMEOUT_MS) { photos.search(req.query, req.caption) } }
            }.awaitAll()
        }.toMap()
        wanted.forEach { req ->
            android.util.Log.i(TAG, "Tìm ảnh \"${req.query}\" ⇒ ${cards[req]?.title ?: "không có ảnh phù hợp"}")
        }
        val usedUrls = HashSet<String>()
        return PhotoTag.replaceRequests(answer) { req ->
            cards[req]?.takeIf { usedUrls.add(it.url) }?.let { PhotoTag.encode(it) }
        }
    }

    private companion object {
        const val MAX_PHOTOS = 4
        const val SEARCH_TIMEOUT_MS = 10_000L
        const val TAG = "AnswerPhoto"
    }
}
