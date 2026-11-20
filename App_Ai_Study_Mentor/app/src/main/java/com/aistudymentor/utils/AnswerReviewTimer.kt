package com.aistudymentor.utils

import java.util.UUID
import kotlin.math.abs

/** Một khoảng đọc nhìn thấy, không chứa nội dung câu trả lời. UTC, [startedAt, endedAt). */
@kotlinx.serialization.Serializable
data class AnswerReviewSlice(
    @kotlinx.serialization.Required val uid: String = UUID.randomUUID().toString(),
    val messageUid: String,
    val startedAt: Long,
    val endedAt: Long
)

/**
 * F31: dùng elapsedRealtime, không lấy hiệu giờ hệ thống làm thời lượng.
 * Sample mỗi giây; ngắt focus/pause flush ngay. Khoảng treo >2s hoặc đổi đồng hồ bị bỏ.
 * Không suy ra người dùng đã hiểu bài; chỉ đo thời gian nội dung cũ nằm trong vùng đọc.
 */
class AnswerReviewTimer {
    private var previousUid: String? = null
    private var previousElapsed = 0L
    private var previousWall = 0L
    private var pending: AnswerReviewSlice? = null

    fun sample(uid: String?, elapsed: Long, wall: Long): List<AnswerReviewSlice> {
        val result = mutableListOf<AnswerReviewSlice>()
        val delta = elapsed - previousElapsed
        val old = previousUid
        if (old != null && delta in 1..2_000 && wall >= 0 &&
            abs((wall - previousWall) - delta) <= 2_000) {
            val end = previousWall + delta
            val current = pending
            if (current != null && current.messageUid == old && current.endedAt == previousWall) {
                pending = current.copy(endedAt = end)
            } else {
                pending?.let(result::add)
                pending = AnswerReviewSlice(messageUid = old, startedAt = previousWall, endedAt = end)
            }
        } else if (old != null && (delta != 0L || abs(wall - previousWall) > 2_000)) {
            pending?.let(result::add)
            pending = null
        }
        if (uid != old || (pending?.let { it.endedAt - it.startedAt >= 5_000 } == true)) {
            pending?.let(result::add)
            pending = null
        }
        previousUid = uid
        previousElapsed = elapsed
        previousWall = wall
        return result
    }
}

/** Hợp các khoảng chồng nhau (nhiều cửa sổ), rồi chia đúng ngày Việt Nam. */
fun answerReviewByDay(intervals: List<Pair<Long, Long>>): Map<String, Long> {
    val result = sortedMapOf<String, Long>()
    var start: Long? = null
    var end = 0L
    fun emitRange(from: Long, until: Long) {
        var cursor = from
        while (cursor < until) {
            val day = DateUtils.toVnDate(cursor)
            val midnight = day.plusDays(1).atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli()
            val next = minOf(until, midnight)
            result.merge(day.toString(), next - cursor, Long::plus)
            cursor = next
        }
    }
    intervals.filter { it.first >= 0 && it.second > it.first }.sortedBy { it.first }.forEach { (a, b) ->
        val current = start
        if (current == null) { start = a; end = b }
        else if (a <= end) end = maxOf(end, b)
        else { emitRange(current, end); start = a; end = b }
    }
    start?.let { emitRange(it, end) }
    return result
}
