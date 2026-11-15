package com.aistudymentor.data.local

import androidx.room.TypeConverter
import com.aistudymentor.utils.AppJson

/**
 * Chuyển kiểu cho Room (06, Mục 6.1 — quy ước R8):
 * danh sách `List<String>` (vd `subjects`, `accepted_answers`) lưu thành chuỗi JSON,
 * giống kiểu `jsonb` ở server.
 *
 * Đăng ký 1 lần ở `@TypeConverters` của [AppDatabase] ⇒ mọi Entity dùng được.
 */
class Converters {

    /** `["MATH","PHYSICS"]` ⇒ chuỗi JSON để lưu vào cột TEXT. */
    @TypeConverter
    fun fromList(list: List<String>): String = AppJson.encodeToString(list)

    /** Chuỗi JSON trong DB ⇒ danh sách. Chuỗi rỗng / sai định dạng ⇒ danh sách rỗng (không làm crash app). */
    @TypeConverter
    fun toList(json: String): List<String> =
        runCatching { AppJson.decodeFromString<List<String>>(json) }.getOrDefault(emptyList())
}
