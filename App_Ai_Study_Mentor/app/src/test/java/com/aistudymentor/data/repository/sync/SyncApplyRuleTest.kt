package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.remote.dto.record.FeedbackDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

/** A2-M2 — luật áp dụng 1 bản ghi pull về (11 Mục 3.1, 3.7 D5, 3.10 D9), dùng chung cho 10 handler. */
class SyncApplyRuleTest {
    private val serverData = buildJsonObject { put("title", "Toán") }
    private val sameData = buildJsonObject { put("title", "Toán") }
    private val otherData = buildJsonObject { put("title", "Lý") }
    private fun item(version: Int, deleted: Boolean = false) =
        SyncItemDto(uid = "u", rowVersion = version, deleted = deleted, seq = 1, data = if (deleted) JsonObject(emptyMap()) else serverData)

    private fun decide(localVersion: Int?, localData: JsonObject?, pending: Boolean, item: SyncItemDto) =
        SyncApplyRule.decide(localVersion, localData, pending, item)

    @Test fun t15_mayChuaCo_Them() =
        assertEquals(SyncAction.INSERT, decide(null, null, pending = false, item(1)))

    @Test fun t16_outboxConDong_GiuBanMay() =
        assertEquals(SyncAction.KEEP_LOCAL, decide(2, otherData, pending = true, item(5)))

    @Test fun t17_serverMoiHon_GhiDe() =
        assertEquals(SyncAction.OVERWRITE, decide(2, otherData, pending = false, item(3)))

    @Test fun t18_bangVersion_KhacNoiDung_BiChamD1_GhiDe() =
        assertEquals(SyncAction.OVERWRITE, decide(3, otherData, pending = false, item(3)))

    @Test fun t19_bangVersion_GiongNoiDung_D9_BoQua() =
        assertEquals(SyncAction.SKIP, decide(3, sameData, pending = false, item(3)))

    @Test fun t20_serverCuHon_BoQua() =
        assertEquals(SyncAction.SKIP, decide(4, otherData, pending = false, item(3)))

    @Test fun t21_daXoa_MayCo_XoaKeCaConOutbox() {
        assertEquals(SyncAction.DELETE, decide(2, otherData, pending = false, item(3, deleted = true)))
        assertEquals("xóa thắng sửa", SyncAction.DELETE, decide(9, otherData, pending = true, item(3, deleted = true)))
    }

    @Test fun t22_daXoa_MayChuaCo_BoQua() =
        assertEquals(SyncAction.SKIP, decide(null, null, pending = false, item(3, deleted = true)))

    @Test fun t19b_D9_jsonServerGhiDuFieldNullMacDinh_VanCoiLaGiong() {
        // Server ghi đủ field (null, false, "new", []) — bản máy dựng bằng AppJson thì bỏ ⇒ phải chuẩn hóa trước khi so
        val raw = AppJson.parseToJsonElement("""{"category":"bug","content":"Lỗi","status":"new","adminNote":null,"createdAt":"2026-11-22T05:00:00Z"}""")
        val local = AppJson.encodeToJsonElement(FeedbackDto.serializer(), FeedbackDto("bug", "Lỗi", createdAt = "2026-11-22T05:00:00Z"))
        val serverItem = SyncItemDto(uid = "f", rowVersion = 1, seq = 1, data = raw)

        assertEquals("không chuẩn hóa ⇒ bị coi là khác", SyncAction.OVERWRITE, SyncApplyRule.decide(1, local, false, serverItem))
        assertEquals(SyncAction.SKIP, SyncApplyRule.decide(1, local, false, serverItem.decodeNormalized(FeedbackDto.serializer()).second))
    }
}
