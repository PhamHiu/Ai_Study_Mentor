package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.remote.dto.sync.SyncChangeDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto

/**
 * 1 lớp / 1 loại dữ liệu đồng bộ (11, Mục 2.7). Chỉ `SyncRepositoryImpl` dùng (A3); đăng ký `@Binds @IntoSet`.
 * Thêm loại dữ liệu mới = thêm 1 handler + 1 dòng DI, không sửa `SyncRepositoryImpl`, không thêm endpoint.
 */
interface ISyncHandler {
    /** `AppConstants.SyncEntity.*` */
    val entity: String

    /** PUSH: dựng snapshot từ Room lúc gửi. `null` ⇒ bản ghi đã bị xóa ở máy ⇒ gửi dấu xóa (D5). */
    suspend fun loadChange(uid: String): SyncChangeDto?

    /**
     * PULL: áp dụng 1 bản ghi server theo [SyncApplyRule] (11 Mục 3.1, 3.7, 3.10). Gọi BÊN TRONG transaction của trang pull.
     * @param hasPendingChange còn dòng Outbox của bản ghi này.
     * @return `false` ⇒ chưa có bản ghi cha ⇒ dừng loại này, không lưu con trỏ.
     */
    suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean

    /**
     * Tải lại toàn bộ + đối chiếu (11 Mục 3.7): `uid` mọi bản ghi loại này ở máy. Rỗng (mặc định) ⇒ loại KHÔNG đối chiếu
     * (`profile`, `user_reward`, loại chỉ thêm). Chỉ `conversation`, `message`, `game`, `attempt`, `notification` ghi đè.
     */
    suspend fun localUids(): List<String> = emptyList()
}
