package com.aistudymentor.data.repository

import com.aistudymentor.data.local.dao.ConfigDao
import com.aistudymentor.utils.AppConstants.ConfigKey
import com.aistudymentor.utils.AppConstants.Defaults
import com.aistudymentor.utils.AppJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import javax.inject.Inject

/**
 * Đọc cấu hình từ bảng `app_settings` (qua [ConfigDao]); thiếu / sai kiểu ⇒ giá trị mặc định.
 * Xem quy tắc ở [IConfigRepository].
 */
class ConfigRepositoryImpl @Inject constructor(
    private val configDao: ConfigDao
) : IConfigRepository {

    override suspend fun getInt(key: String, default: Int?): Int =
        (read(key) as? JsonPrimitive)?.intOrNull
            ?: default ?: INT_DEFAULTS[key] ?: 0

    override suspend fun getString(key: String): String? =
        (read(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    override suspend fun getIntList(key: String): List<Int> =
        (read(key) as? JsonArray)
            ?.map { (it as? JsonPrimitive)?.intOrNull ?: return INT_LIST_DEFAULTS[key].orEmpty() }   // 1 phần tử sai ⇒ dùng mặc định
            ?: INT_LIST_DEFAULTS[key].orEmpty()

    override suspend fun getStringList(key: String): List<String> =
        (read(key) as? JsonArray)
            ?.map { (it as? JsonPrimitive)?.contentOrNull ?: return STRING_LIST_DEFAULTS[key].orEmpty() }
            ?: STRING_LIST_DEFAULTS[key].orEmpty()

    /** Đọc setting rồi parse JSON. Không có dòng hoặc JSON lỗi ⇒ `null` (để hàm gọi dùng mặc định). */
    private suspend fun read(key: String): JsonElement? {
        val raw = configDao.get(key)?.settingValue ?: return null
        return runCatching { AppJson.parseToJsonElement(raw) }.getOrNull()
    }

    private companion object {
        /** Mặc định của các khóa kiểu số (06, Mục 6.1 — cột "Mặc định"). */
        val INT_DEFAULTS = mapOf(
            ConfigKey.QUOTA_CHAT_PER_DAY to Defaults.CHAT_PER_DAY,
            ConfigKey.QUOTA_GAME_PER_DAY to Defaults.GAME_PER_DAY,
            ConfigKey.GAME_MAX_QUESTIONS to Defaults.MAX_QUESTIONS,
            ConfigKey.GAME_EXAM_MINUTES_PER_QUESTION to Defaults.EXAM_MINUTES_PER_QUESTION
        )
        val INT_LIST_DEFAULTS = mapOf(
            ConfigKey.XP_LEVEL_THRESHOLDS to Defaults.LEVEL_THRESHOLDS,
            ConfigKey.XP_STAGE_REWARD to Defaults.STAGE_REWARD
        )
        val STRING_LIST_DEFAULTS = mapOf(
            ConfigKey.ABUSE_BLOCKED_KEYWORDS to Defaults.BLOCKED_KEYWORDS
        )
    }
}
