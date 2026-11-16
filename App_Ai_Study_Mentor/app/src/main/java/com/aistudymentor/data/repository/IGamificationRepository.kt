package com.aistudymentor.data.repository

import com.aistudymentor.data.remote.dto.config.LevelRewardDto
import com.aistudymentor.data.remote.dto.gamification.LeaderboardDto
import com.aistudymentor.data.remote.dto.gamification.XpStatusDto
import com.aistudymentor.data.remote.dto.record.UserRewardDto
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow

/**
 * Hợp đồng phần D cho XP / level / streak / reward (06, Mục 5.1; 09, Mục 3).
 * Đọc và ghi Room trước, backup qua Outbox sau. B/C gọi interface này từ UseCase.
 */
interface IGamificationRepository {

    /** null khi Room chưa có hồ sơ; mốc level lấy từ cấu hình, ngày streak theo giờ Việt Nam. */
    fun observeXpStatus(): Flow<XpStatusDto?>

    /**
     * Cộng XP và trả số XP THỰC cộng; Success(0) nếu bị trùng / hết lượt trong ngày hoặc xpAmount = 0.
     * sourceType lấy từ AppConstants.XpSourceType, sourceRefUid là UUID ổn định của bản ghi nguồn:
     * - chat: uid tin nhắn AI đã lưu thành công; một lần cho cặp (chat, uid).
     * - quiz / practice: uid attempt DONE được thưởng lần đầu; một lần cho cặp (sourceType, uid).
     * - review: uid hội thoại; tối đa một lần / hội thoại / ngày Việt Nam.
     * - retake: uid QUIZ (không phải uid attempt); tối đa một lần / quiz / ngày Việt Nam.
     *
     * UseCase chọn nguồn và tính số XP theo AppConstants.Xp / cấu hình màn; C chịu trách nhiệm
     * phân biệt lượt đầu và làm lại. B chỉ cộng sau khi lưu câu trả lời, không cộng cho improve.
     *
     * Implementation phải kiểm tra trùng VÀ ghi ledger, cập nhật profile (XP/level/streak,
     * rowVersion + 1), mở reward, xếp Outbox xp/profile/user_reward trong CÙNG một transaction.
     * Dùng cùng một thời điểm cho kiểm tra và ghi; chỉ hẹn SyncScheduler sau khi commit thành công.
     * Không dựa vào việc caller gọi hasXpToday trước: các lời gọi đồng thời vẫn chỉ được cộng một lần.
     * Không ghi ledger / đổi streak với Success(0). sourceType sai, uid rỗng/sai UUID hoặc XP âm
     * trả AppResult.Error với VALIDATION_ERROR; chưa có profile trả NO_DATA.
     *
     * Retry không được ghi đè xp_earned đã lưu của attempt bằng 0; caller đọc kết quả đã lưu khi cần.
     */
    suspend fun addXp(sourceType: String, sourceRefUid: String, xpAmount: Int): AppResult<Int>

    /**
     * Chốt XP THỰC của attempt DONE có xpEarned = null. UseCase chọn nguồn và số XP.
     * Ghi ledger/profile/reward VÀ attempt.xpEarned + rowVersion/Outbox cùng transaction.
     * Nguồn quiz/practice dùng UID attempt, retake dùng UID quiz; kiểm giới hạn theo ngày cộng XP.
     * Success(n) là XP của lượt này, kể cả 0; gọi lại trả kết quả đã chốt, không cộng lại.
     * Error giữ xpEarned = null để gọi lại an toàn, không làm mất điểm/câu trả lời đã nộp.
     * Không dùng addXp riêng rồi ghi xpEarned ở transaction khác cho luồng nộp bài.
     */
    suspend fun settleAttemptXp(attemptLocalId: Long, sourceType: String, xpAmount: Int): AppResult<Int>

    /**
     * Có ledger cho cặp (sourceType, sourceRefUid) trong [00:00 hôm nay, 00:00 ngày mai),
     * múi giờ Asia/Ho_Chi_Minh (DateUtils.VN_ZONE). Cùng quy ước UUID như addXp.
     * Chỉ đọc, dùng kiểm tra/gợi ý UI; false không bảo đảm lần addXp tiếp theo sẽ được cộng.
     * chat/quiz/practice chống trùng trên toàn bộ ledger, không chỉ trong ngày hôm nay.
     */
    suspend fun hasXpToday(sourceType: String, sourceRefUid: String): Boolean

    /**
     * Danh mục Room theo levelRequired/rewardId; gộp trạng thái user ở GetRewardsUseCase.
     * Khi có hồ sơ, khởi tạo mặc định nếu toàn bộ danh mục trống và mở các thưởng đủ cấp từ ledger.
     * Giữ danh mục đang có, UID/trạng thái đã mở/nhận; chỉ phần mở mới ghi user_reward + Outbox.
     * Không có hồ sơ trả danh sách rỗng. Lỗi Room được truyền tới ViewModel để thử lại.
     */
    fun observeRewards(): Flow<List<LevelRewardDto>>

    /** Các reward đã mở; tự đối chiếu cấp như observeRewards, không có dòng cho thưởng còn khóa. */
    fun observeUserRewards(): Flow<List<UserRewardDto>>

    /**
     * Đối chiếu cấp thực nếu chưa có bản ghi mở, rồi nhận: cập nhật claimed/claimedAt, tăng rowVersion + Outbox user_reward trong
     * một transaction, rồi hẹn đồng bộ. Gọi lại reward đã nhận trả trạng thái hiện có, không nhận lại.
     * Reward chưa mở trả AppResult.Error với FORBIDDEN; không tồn tại trả NO_DATA.
     */
    suspend fun claimReward(rewardId: Long): AppResult<UserRewardDto>

    /** Chỉ dùng giai đoạn có server, cần mạng; không cache Room (09, Mục 4.2/4.3). */
    suspend fun getLeaderboard(): AppResult<LeaderboardDto>
}
