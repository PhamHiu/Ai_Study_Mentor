package com.aistudymentor.data.remote.dto.sync

import com.aistudymentor.data.remote.dto.common.ApiResponse
import com.aistudymentor.data.remote.dto.config.ConfigResponseDto
import com.aistudymentor.utils.AppJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A1a-M1 — DTO đồng bộ + config đọc / ghi đúng JSON server (11 Mục 2.6, 05 Mục 5.7) bằng `AppJson`. */
class SyncDtoJsonTest {

    @Test fun push_GhiJson_BoFieldMacDinh_J1() {
        val body = SyncPushRequestDto(listOf(
            SyncChangeDto(entity = "message", uid = "9a77", rowVersion = 2, data = buildJsonObject { put("bookmark", true) }),
            SyncChangeDto(entity = "conversation", uid = "4f1c", rowVersion = 3, deleted = true, data = JsonObject(emptyMap()))
        ))

        val json = AppJson.parseToJsonElement(AppJson.encodeToString(SyncPushRequestDto.serializer(), body)).jsonObject
        val changes = json["changes"]!!.jsonArray.map { it.jsonObject }

        assertEquals("deleted = false là mặc định ⇒ không gửi", setOf("entity", "uid", "rowVersion", "data"), changes[0].keys)
        assertEquals(2, changes[0]["rowVersion"]!!.jsonPrimitive.int)
        assertTrue(changes[1]["deleted"]!!.jsonPrimitive.boolean)
    }

    @Test fun push_DocKetQuaServer() {
        val raw = """{"success":true,"message":null,"data":{"results":[
            {"entity":"message","uid":"9a77","status":"APPLIED","errorCode":null},
            {"entity":"game","uid":"77ab","status":"RETRY","errorCode":"PARENT_MISSING"}]},"errorCode":null}"""

        val res = AppJson.decodeFromString(ApiResponse.serializer(SyncPushResultDto.serializer()), raw).data!!

        assertEquals(listOf("APPLIED", "RETRY"), res.results.map { it.status })
        assertNull(res.results[0].errorCode)
        assertEquals("PARENT_MISSING", res.results[1].errorCode)
    }

    @Test fun pull_DocTrangServer_GomBanDaXoa() {
        val raw = """{"success":true,"data":{"items":[
            {"uid":"9a77","rowVersion":2,"seq":1533,"data":{"content":"x = 2"},"deleted":false},
            {"uid":"4f1c","rowVersion":5,"seq":1534,"data":{},"deleted":true}],
            "nextAfter":1534,"hasMore":true}}"""

        val page = AppJson.decodeFromString(ApiResponse.serializer(SyncPullResponseDto.serializer()), raw).data!!

        assertEquals(listOf(1533L, 1534L), page.items.map { it.seq })
        assertEquals(listOf(false, true), page.items.map { it.deleted })
        assertEquals("x = 2", page.items[0].data.jsonObject["content"]!!.jsonPrimitive.content)
        assertEquals(1534L, page.nextAfter)
        assertTrue(page.hasMore)
    }

    @Test fun pull_ThieuDeleted_MacDinhFalse() {
        val item = AppJson.decodeFromString(SyncItemDto.serializer(), """{"uid":"a","rowVersion":1,"seq":9,"data":{}}""")

        assertFalse(item.deleted)
    }

    @Test fun config_Changed_DocSettingsRewardsLatestSeq() {
        val raw = """{"success":true,"data":{"changed":true,"version":12,
            "latestSeq":{"message":1533,"profile":0},
            "settings":{"ai.primary_model":"deepseek-v4.1-flash","quota.daily_chat":30,"abuse.blocked_keywords":["a","b"]},
            "rewards":[{"rewardId":1,"levelRequired":2,"rewardName":"Mèo","rewardType":"avatar","rewardValue":"cat"}]}}"""

        val cfg = AppJson.decodeFromString(ApiResponse.serializer(ConfigResponseDto.serializer()), raw).data!!

        assertTrue(cfg.changed)
        assertEquals(12L, cfg.version)
        assertEquals(mapOf("message" to 1533L, "profile" to 0L), cfg.latestSeq)
        assertEquals("deepseek-v4.1-flash", cfg.settings!!["ai.primary_model"]!!.jsonPrimitive.content)
        assertEquals(30, cfg.settings["quota.daily_chat"]!!.jsonPrimitive.int)
        assertEquals("cat", cfg.rewards!!.single().rewardValue)
    }

    @Test fun config_KhongDoi_SettingsRewardsNull() {
        val raw = """{"success":true,"data":{"changed":false,"version":12,"latestSeq":{"message":1533},"settings":null,"rewards":null}}"""

        val cfg = AppJson.decodeFromString(ApiResponse.serializer(ConfigResponseDto.serializer()), raw).data!!

        assertFalse(cfg.changed)
        assertNull(cfg.settings)
        assertNull(cfg.rewards)
        assertEquals(1533L, cfg.latestSeq["message"])
    }
}
