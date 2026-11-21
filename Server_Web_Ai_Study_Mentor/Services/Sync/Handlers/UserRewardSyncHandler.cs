using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services.Sync.Handlers;

/// <summary>
/// <c>user_reward</c> — gộp D3 (11 Mục 3.2), không so version: <c>status</c> lấy bậc cao hơn (<c>unclaimed &lt; claimed</c>),
/// <c>claimed_at</c> giữ bản có giá trị, <c>row_version = max</c> ⇒ luôn APPLIED.
/// Không thấy <c>uid</c> ⇒ tìm theo (user, reward): 2 máy mở cùng reward ⇒ gộp vào dòng đã có (S0.3 #9).
/// </summary>
public class UserRewardSyncHandler(
    ISyncRowRepository<UserLevelReward> rewards,
    IUserRewardRepository userRewards,
    ISettingRepository settings,
    IUnitOfWork unitOfWork) : ISyncHandler
{
    public string Entity => SyncEntity.UserReward;

    public async Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct = default)
    {
        var uid = Guid.Parse(change.Uid);
        var row = await rewards.GetByUidAsync(uid, ct);
        if (row != null && row.UserId != userId) throw SyncRules.Forbidden();

        if (change.Deleted)
        {
            if (row == null || row.IsDeleted) return SyncRules.Result(change, PushStatus.Ignored);
            rewards.SoftDelete(row, change.RowVersion);
            await unitOfWork.SaveChangesAsync(ct);
            return SyncRules.Result(change, PushStatus.Applied);
        }

        var dto = SyncData.Parse<UserRewardDto>(change.Data);
        if ((await settings.GetLevelRewardsAsync(ct)).All(r => r.RewardId != dto.RewardId))
            throw SyncData.Invalid($"rewardId không có: {dto.RewardId}");
        var status = SyncData.OneOf(dto.Status, "status", RewardStatus.All);
        var unlockedAt = SyncData.Time(dto.UnlockedAt, "unlockedAt");
        var claimedAt = dto.ClaimedAt is null ? (DateTime?)null : SyncData.Time(dto.ClaimedAt, "claimedAt");
        if (row != null && row.RewardId != dto.RewardId) throw SyncData.Invalid("Không đổi reward của uid");

        row ??= await userRewards.GetByRewardAsync(userId, dto.RewardId, ct);
        if (row == null)
        {
            rewards.Add(new UserLevelReward
            {
                Uid = uid,
                UserId = userId,
                RewardId = dto.RewardId,
                Status = status,
                UnlockedAt = unlockedAt,
                ClaimedAt = claimedAt,
                RowVersion = change.RowVersion,
            });
            await unitOfWork.SaveChangesAsync(ct);
            return SyncRules.Result(change, PushStatus.Applied);
        }

        if (row.IsDeleted)
        {
            await rewards.TouchAsync(row.Uid, ct); // D5
            return SyncRules.Result(change, PushStatus.Ignored);
        }

        if (RewardStatus.Rank(status) > RewardStatus.Rank(row.Status)) row.Status = status;
        row.ClaimedAt ??= claimedAt;
        row.RowVersion = Math.Max(row.RowVersion, change.RowVersion);
        await unitOfWork.SaveChangesAsync(ct);
        // Gộp có thể không đổi field nào ⇒ vẫn chạm để máy gửi pull lại bản server (+ nhận uid server khi khác uid)
        await rewards.TouchAsync(row.Uid, ct);
        return SyncRules.Result(change, PushStatus.Applied);
    }

    public async Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct = default) =>
        SyncPage<UserLevelReward>.From(await rewards.GetPageAsync(r => r.UserId == userId, after, limit + 1, ct), limit)
            .ToResponse(after, r => r.SyncSeq, rows => rows.Select(r => SyncRules.Item(r, () =>
                new UserRewardDto(r.RewardId, r.Status, SyncTime.Format(r.UnlockedAt), SyncTime.Format(r.ClaimedAt)))));
}
