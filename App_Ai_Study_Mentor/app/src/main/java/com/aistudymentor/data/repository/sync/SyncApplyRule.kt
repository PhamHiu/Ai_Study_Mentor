package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppJson
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement

/** Việc handler làm với 1 bản ghi pull về. */
enum class SyncAction {
    /** Máy chưa có `uid` ⇒ thêm mới. */
    INSERT,
    /** Ghi đè bằng bản server, `row_version` máy = `rowVersion` server. */
    OVERWRITE,
    /** Còn dòng Outbox ⇒ giữ bản máy (sẽ push), chỉ nhận field server sở hữu. */
    KEEP_LOCAL,
    /** Không làm gì. */
    SKIP,
    /** Xóa ở máy + xóa dòng Outbox (xóa thắng sửa). */
    DELETE
}

/** Luật áp dụng 1 bản ghi pull về — hàm thuần, dùng chung cho 10 handler (11 Mục 3.1, 3.7 D5, 3.10 D9). */
object SyncApplyRule {
    /**
     * @param localVersion `row_version` bản máy; `null` ⇒ máy chưa có `uid`.
     * @param localData `data` dựng từ bản máy bằng CÙNG hàm của `loadChange` — so với `item.data` (D9).
     */
    fun decide(localVersion: Int?, localData: JsonElement?, hasPendingChange: Boolean, item: SyncItemDto): SyncAction = when {
        item.deleted -> if (localVersion == null) SyncAction.SKIP else SyncAction.DELETE
        localVersion == null -> SyncAction.INSERT
        hasPendingChange -> SyncAction.KEEP_LOCAL
        item.rowVersion > localVersion -> SyncAction.OVERWRITE
        item.rowVersion == localVersion && item.data != localData -> SyncAction.OVERWRITE   // bị chạm theo D1
        else -> SyncAction.SKIP                                                           // bằng + giống (D9) hoặc cũ hơn
    }
}

/**
 * Đọc `data` của bản ghi pull về thành DTO và trả lại [SyncItemDto] có `data` CHUẨN HÓA (ghi lại bằng `AppJson`, bỏ field
 * null / mặc định như bản máy tự dựng) ⇒ so D9 không bị lệch do server ghi đủ field. [strip] bỏ field chỉ server trả
 * (vd `profile.email`, `totalXp`) trước khi so.
 */
internal fun <T> SyncItemDto.decodeNormalized(serializer: KSerializer<T>, strip: (T) -> T = { it }): Pair<T, SyncItemDto> {
    val dto = AppJson.decodeFromJsonElement(serializer, data)
    return dto to if (deleted) this else copy(data = AppJson.encodeToJsonElement(serializer, strip(dto)))
}
