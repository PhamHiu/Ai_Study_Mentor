package com.aistudymentor.utils

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Xử lý thời gian dùng chung (06, Mục 4 — `utils/DateUtils.kt`).
 *
 * Quy ước của dự án (06, Mục 6.1 — R7):
 * - Room lưu thời gian dạng `Long` = epoch millis **UTC**.
 * - API / DTO dùng chuỗi **ISO 8601 UTC**, vd `2026-11-15T03:00:00Z`.
 * - Hiển thị cho người dùng theo **giờ Việt Nam** (UTC+7).
 */
object DateUtils {

    /** Múi giờ hiển thị và tính "hôm nay" (quota, XP 1 lần/ngày, streak). */
    val VN_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")

    private val DISPLAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy")

    /** Epoch millis ⇒ chuỗi ISO 8601 UTC (gửi lên server). Vd `0` ⇒ `1970-01-01T00:00:00Z`. */
    fun toIso(epochMillis: Long): String = Instant.ofEpochMilli(epochMillis).toString()

    /**
     * Chuỗi ISO 8601 ⇒ epoch millis. Nhận cả dạng `…Z` lẫn có độ lệch `…+07:00`.
     * @throws java.time.format.DateTimeParseException nếu chuỗi sai định dạng.
     */
    fun parseIso(iso: String): Long =
        runCatching { Instant.parse(iso) }
            .getOrElse { OffsetDateTime.parse(iso).toInstant() }
            .toEpochMilli()

    /** Epoch millis ⇒ chuỗi hiển thị giờ Việt Nam, vd `10:00 15/11/2026`. */
    fun formatVn(epochMillis: Long): String =
        Instant.ofEpochMilli(epochMillis).atZone(VN_ZONE).format(DISPLAY_FORMAT)

    /**
     * Mốc 00:00 hôm nay theo giờ Việt Nam (epoch millis).
     * Dùng để đếm "trong ngày": quota AI, XP ôn tập / làm lại 1 lần mỗi ngày.
     * @param nowMillis thời điểm hiện tại (truyền vào để test được).
     */
    fun startOfTodayMillis(nowMillis: Long = System.currentTimeMillis()): Long =
        Instant.ofEpochMilli(nowMillis).atZone(VN_ZONE).toLocalDate()
            .atStartOfDay(VN_ZONE).toInstant().toEpochMilli()

    /** Ngày (giờ Việt Nam) của 1 thời điểm — dùng tính streak theo ngày. */
    fun toVnDate(epochMillis: Long): LocalDate = Instant.ofEpochMilli(epochMillis).atZone(VN_ZONE).toLocalDate()
}
