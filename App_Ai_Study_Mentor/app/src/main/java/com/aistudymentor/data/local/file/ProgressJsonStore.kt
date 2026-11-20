package com.aistudymentor.data.local.file

import android.content.Context
import android.util.AtomicFile
import com.aistudymentor.data.remote.dto.progress.StoredProgressInsightDto
import com.aistudymentor.utils.AnswerReviewSlice
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.DateUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.withLock

/**
 * JSON riêng của app, tách owner bằng tên thư mục SHA-256; không phải Room/Outbox.
 * noBackupFilesDir giữ qua lần mở app, không đưa số liệu/nhận xét vào backup hệ thống.
 * Mọi thao tác đĩa gọi trên IO. Lock dùng chung theo đường dẫn, kể cả khi tạo lại repository.
 */
@Singleton
class ProgressJsonStore internal constructor(
    internal val directory: File,
    private val beforeCommit: () -> Unit = {}
) {
    @Inject constructor(@ApplicationContext context: Context) :
        this(File(context.noBackupFilesDir, "progress_json"))

    private class Signal {
        val lock = ReentrantLock()
        val revision = MutableStateFlow(0L)
    }
    private val signal = signals.getOrPut(directory.canonicalPath) { Signal() }
    val changes: StateFlow<Long> get() = signal.revision

    @Serializable
    private data class ReviewDay(
        val version: Int = 1,
        val ownerUid: String,
        val day: String,
        val intervals: List<AnswerReviewSlice> = emptyList()
    )
    @Serializable
    private data class InsightFile(
        val version: Int = 1,
        val ownerUid: String,
        val report: StoredProgressInsightDto
    )

    internal fun ownerDirectory(owner: String): File {
        require(owner.isNotBlank())
        val key = MessageDigest.getInstance("SHA-256").digest(owner.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(directory, key)
    }

    fun appendReview(owner: String, slice: AnswerReviewSlice) = signal.lock.withLock {
        require(validSlice(slice))
        val day = DateUtils.toVnDate(slice.startedAt).toString()
        val file = File(ownerDirectory(owner), "review-$day.json")
        val previous = readReviewDay(file, owner, day)
        if (previous.intervals.any { it.uid == slice.uid }) return@withLock
        write(file, json.encodeToString(previous.copy(intervals = previous.intervals + slice)))
    }

    fun reviewIntervals(owner: String, from: Long?, until: Long?): List<AnswerReviewSlice> =
        signal.lock.withLock {
            val firstDay = from?.let { DateUtils.toVnDate((it - 10_000).coerceAtLeast(0)).toString() }
            val lastDay = until?.let { DateUtils.toVnDate((it - 1).coerceAtLeast(0)).toString() }
            val directory = ownerDirectory(owner)
            if (!directory.exists()) return@withLock emptyList()
            val names = directory.list()?.map { it.removeSuffix(".bak") }?.distinct()
                ?: throw IOException("Không đọc được thư mục thời gian ôn tập.")
            names.filter { REVIEW_FILE.matches(it) }.sorted().flatMap { name ->
                val day = name.removePrefix("review-").removeSuffix(".json")
                if ((firstDay != null && day < firstDay) || (lastDay != null && day > lastDay)) emptyList()
                else readReviewDay(File(directory, name), owner, day).intervals.mapNotNull { slice ->
                    val start = maxOf(slice.startedAt, from ?: slice.startedAt)
                    val end = minOf(slice.endedAt, until ?: slice.endedAt)
                    if (start < end) slice.copy(startedAt = start, endedAt = end) else null
                }
            }
        }

    fun insight(owner: String, period: String): StoredProgressInsightDto? = signal.lock.withLock {
        require(period in PERIODS)
        val body = read(File(ownerDirectory(owner), "insight-$period.json")) ?: return@withLock null
        val envelope = json.decodeFromString<InsightFile>(body)
        if (envelope.version != 1 || envelope.ownerUid != owner ||
            envelope.report.ownerUid != owner || envelope.report.period != period)
            throw IOException("Nhận xét JSON không đúng tài khoản hoặc định dạng.")
        envelope.report
    }

    fun saveInsight(report: StoredProgressInsightDto) = signal.lock.withLock {
        require(report.period in PERIODS)
        val previous = try { insight(report.ownerUid, report.period) }
        catch (_: kotlinx.serialization.SerializationException) { null } // Nhận xét mới hợp lệ có thể thay cache hỏng.
        if (previous != null && previous.generatedAt > report.generatedAt) return@withLock
        write(File(ownerDirectory(report.ownerUid), "insight-${report.period}.json"),
            json.encodeToString(InsightFile(ownerUid = report.ownerUid, report = report)))
    }

    /** Dọn cùng dữ liệu cũ khi A chuyển tài khoản, không trộn file của hai user. */
    fun clearOwner(owner: String) = signal.lock.withLock {
        val folder = ownerDirectory(owner)
        if (folder.exists() && !folder.deleteRecursively()) throw IOException("Chưa dọn được dữ liệu ôn tập cũ.")
        signal.revision.value++
    }

    private fun readReviewDay(file: File, owner: String, day: String): ReviewDay {
        val body = read(file) ?: return ReviewDay(ownerUid = owner, day = day)
        val result = json.decodeFromString<ReviewDay>(body)
        if (result.version != 1 || result.ownerUid != owner || result.day != day ||
            result.intervals.any { !validSlice(it) || DateUtils.toVnDate(it.startedAt).toString() != day } ||
            result.intervals.distinctBy { it.uid }.size != result.intervals.size)
            throw IOException("Dữ liệu thời gian ôn tập JSON không hợp lệ.")
        return result
    }

    private fun read(file: File): String? {
        if (!file.exists() && !File(file.path + ".bak").exists()) return null
        val atomic = AtomicFile(file)
        return atomic.openRead().use { stream ->
            if (stream.channel.size() > MAX_FILE_BYTES) throw IOException("File ôn tập vượt giới hạn.")
            stream.readBytes().toString(Charsets.UTF_8)
        }
    }

    private fun write(file: File, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_FILE_BYTES) throw IOException("File ôn tập vượt giới hạn.")
        val parent = file.parentFile!!
        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("Không tạo được thư mục ôn tập.")
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(bytes)
            beforeCommit()
            atomic.finishWrite(stream)
        } catch (error: Throwable) {
            atomic.failWrite(stream)
            throw error
        }
        signal.revision.value++
    }

    private fun validSlice(slice: AnswerReviewSlice) = slice.uid.isNotBlank() &&
        slice.messageUid.isNotBlank() && slice.startedAt >= 0 && slice.endedAt > slice.startedAt &&
        slice.endedAt - slice.startedAt <= 10_000

    companion object {
        private val signals = ConcurrentHashMap<String, Signal>()
        private val json = Json(AppJson) { encodeDefaults = true; prettyPrint = true; coerceInputValues = false }
        private val REVIEW_FILE = Regex("review-\\d{4}-\\d{2}-\\d{2}\\.json")
        private val PERIODS = setOf("WEEK", "MONTH", "ALL")
        private const val MAX_FILE_BYTES = 8 * 1024 * 1024
    }
}
