package com.aistudymentor.data.repository

/**
 * Cổng DUY NHẤT để UseCase đọc cấu hình: quota, số câu tối đa, mốc level, model / prompt AI…
 * (06, Mục 5.1 — `IConfigRepository`). **Chỉ đọc** — việc tải cấu hình về do `ISyncRepository` làm.
 *
 * Quy tắc: chưa có cấu hình (giai đoạn demo, hoặc chưa đăng nhập lần nào) hay giá trị sai kiểu
 * ⇒ trả giá trị mặc định trong `AppConstants.Defaults`. Hàm không bao giờ ném lỗi.
 *
 * Ví dụ trong UseCase:
 * ```
 * val max = configRepository.getInt(AppConstants.ConfigKey.GAME_MAX_QUESTIONS)   // 20
 * ```
 */
interface IConfigRepository {

    /**
     * Đọc số nguyên.
     * @param default dùng khi không có giá trị; `null` ⇒ dùng mặc định của khóa (khóa không có mặc định ⇒ 0).
     */
    suspend fun getInt(key: String, default: Int? = null): Int

    /** Đọc chuỗi (model AI, prompt, khóa AI…); `null` nếu chưa cấu hình và không có mặc định. */
    suspend fun getString(key: String): String?

    /** Đọc danh sách số (vd `xp.level_thresholds`, `xp.stage_reward`). */
    suspend fun getIntList(key: String): List<Int>

    /** Đọc danh sách chuỗi (vd `abuse.blocked_keywords`). */
    suspend fun getStringList(key: String): List<String>
}
