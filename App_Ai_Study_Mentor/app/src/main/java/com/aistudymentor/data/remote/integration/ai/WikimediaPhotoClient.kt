package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.utils.PhotoCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.Normalizer
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tìm ẢNH THẬT minh họa bài học trên Wikimedia Commons (miễn phí, không cần khóa, ảnh giấy phép mở).
 * Chỉ nhận ảnh bitmap, đúng chủ đề (tên/mô tả chứa từ khóa) và không thuộc nội dung nhạy cảm với học sinh.
 */
@Singleton
class WikimediaPhotoClient @Inject constructor() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    /** Ảnh hợp lệ đầu tiên cho [query] (nên là tiếng Anh, có tên riêng / năm), hoặc `null` nếu không có / lỗi mạng. */
    suspend fun search(query: String, caption: String): PhotoCard? = withContext(Dispatchers.IO) {
        val url = HttpUrl.Builder()
            .scheme("https").host("commons.wikimedia.org").addPathSegments("w/api.php")
            .addQueryParameter("action", "query")
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
            .addQueryParameter("generator", "search")
            .addQueryParameter("gsrnamespace", "6")
            .addQueryParameter("gsrsearch", "$query filetype:bitmap")
            .addQueryParameter("gsrlimit", "8")
            .addQueryParameter("prop", "imageinfo")
            .addQueryParameter("iiprop", "url|mime|extmetadata")
            .addQueryParameter("iiurlwidth", "900")
            .addQueryParameter("iiextmetadatafilter", "Artist|LicenseShortName|ImageDescription|Categories|ObjectName")
            .build()
        try {
            client.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val reason = resp.body?.string().orEmpty()
                        .replace(Regex("(?s)<(style|script)[^>]*>.*?</\\1>"), " ")
                        .let { stripHtml(it) }.take(400)
                    android.util.Log.w(TAG, "Commons HTTP ${resp.code} cho \"$query\": $reason")
                    null
                } else {
                    pickBest(resp.body?.string().orEmpty(), query, caption)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            android.util.Log.w(TAG, "Gọi Commons lỗi cho \"$query\": ${e.javaClass.simpleName} ${e.message}")
            null
        }
    }

    companion object {
        /** Wikimedia yêu cầu User-Agent riêng cho ứng dụng (không chứa thông tin người dùng) — dùng cả khi tải ảnh. */
        const val USER_AGENT = "AiStudyMentor/1.0 (https://github.com/PhamHiu/Ai_Study_Mentor; Android educational app) okhttp"
        private const val TAG = "AnswerPhoto"
        private val ALLOWED_MIME = setOf("image/jpeg", "image/png", "image/webp")
        /** Nội dung không phù hợp học sinh — gặp trong tên / mô tả / danh mục ảnh thì bỏ qua. */
        private val BLOCKED = Regex(
            "\\b(nude|nudes|naked|nudity|topless|erotic\\w*|porn\\w*|sex|sexual|genital\\w*|corpses?|dead bod(y|ies)|cadavers?|gore|mutilat\\w*|beheading|executions?|lynching)\\b"
        )
        private val STOP_WORDS = setOf("the", "and", "of", "in", "on", "for", "with", "from", "a", "an", "to")
        private val json = Json { ignoreUnknownKeys = true }

        /** Chọn ảnh tốt nhất từ phản hồi JSON của API Commons (thuần ⇒ kiểm thử trên JVM). */
        fun pickBest(body: String, query: String, caption: String): PhotoCard? {
            val pages = runCatching { json.parseToJsonElement(body).jsonObject["query"]?.jsonObject?.get("pages") as? JsonArray }
                .getOrNull() ?: return null
            val tokens = normalize(query).split(Regex("[^a-z0-9]+"))
                .filter { it.length >= 3 && it !in STOP_WORDS }
                .distinct()

            val candidates = pages.mapNotNull { it as? JsonObject }
                .sortedBy { it["index"]?.jsonPrimitive?.intOrNull ?: Int.MAX_VALUE }
                .mapNotNull { page ->
                    val info = (page["imageinfo"] as? JsonArray)?.firstOrNull()?.jsonObject ?: return@mapNotNull null
                    if (info.str("mime") !in ALLOWED_MIME) return@mapNotNull null
                    val meta = info["extmetadata"] as? JsonObject
                    fun metaValue(key: String) = stripHtml((meta?.get(key) as? JsonObject)?.str("value").orEmpty())
                    val title = page.str("title").orEmpty().removePrefix("File:").substringBeforeLast('.').replace('_', ' ')
                    val described = normalize("$title ${metaValue("ImageDescription")} ${metaValue("ObjectName")}")
                    if (BLOCKED.containsMatchIn(described + " " + normalize(metaValue("Categories")))) return@mapNotNull null
                    val matches = tokens.count { described.contains(it) }
                    if (tokens.isNotEmpty() && matches == 0) return@mapNotNull null
                    val normalizedTitle = normalize(title)
                    val titleMatches = tokens.count { normalizedTitle.contains(it) }
                    // Từ trong tên tệp KHÔNG thuộc chủ đề (bỏ số / ngày tháng): càng ít càng là ảnh tiêu biểu của chủ đề.
                    val offTopicWords = normalizedTitle.split(Regex("[^a-z0-9]+"))
                        .filter { w -> w.length >= 3 && w !in STOP_WORDS && !w.all(Char::isDigit) }
                        .count { w -> tokens.none { t -> w.contains(t) || t.contains(w) } }
                    val url = info.str("thumburl") ?: info.str("url") ?: return@mapNotNull null
                    Candidate(titleMatches, matches + titleMatches, offTopicWords, PhotoCard(
                        url = url,
                        caption = caption,
                        title = title.take(120),
                        artist = metaValue("Artist").take(80),
                        license = metaValue("LicenseShortName").take(40),
                        page = info.str("descriptionurl").orEmpty()
                    ))
                }
            // Ảnh có TÊN tệp nói đúng chủ đề (khớp ≥ nửa từ khóa) ⇒ chọn ảnh ít từ lạc đề nhất, hòa thì theo thứ hạng Commons
            // (tránh ảnh phụ kiểu "Junction of …" / biển tên phố); không ảnh nào như vậy ⇒ ảnh khớp nhiều từ khóa nhất.
            return (candidates.filter { it.titleMatches * 2 >= tokens.size }.minByOrNull { it.offTopicWords }
                ?: candidates.maxByOrNull { it.score })?.card
        }

        private class Candidate(val titleMatches: Int, val score: Int, val offTopicWords: Int, val card: PhotoCard)

        private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

        private fun stripHtml(s: String): String = s.replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'").replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ").trim()

        private fun normalize(s: String): String =
            Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace('đ', 'd')
    }
}
