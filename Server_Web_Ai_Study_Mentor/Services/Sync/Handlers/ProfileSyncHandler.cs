using System.Text.Json;
using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services.Sync.Handlers;

/// <summary>
/// <c>profile</c> = dòng <c>users</c> của chính người gọi; <c>uid</c> = <c>auth_user_id</c>. Không xóa được.
/// Chỉ ghi field app sở hữu; <b>bỏ qua</b> email, role, status, total_xp (kế hoạch S4.4 #1; 11 Mục 3.2).
/// </summary>
public class ProfileSyncHandler(IUserRepository users, IUnitOfWork unitOfWork) : ISyncHandler
{
    public const int DisplayNameMaxLength = 100;
    public const int ExplanationStyleMaxLength = 30;
    public const int UrlAvtMaxLength = 500;

    public string Entity => SyncEntity.Profile;

    public async Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct = default)
    {
        var user = await users.GetByIdAsync(userId, ct) ?? throw SyncRules.Forbidden();
        if (user.AuthUserId != Guid.Parse(change.Uid)) throw SyncRules.Forbidden();
        if (change.Deleted) throw SyncData.Invalid("Không xóa được hồ sơ qua đồng bộ");

        var dto = SyncData.Parse<ProfileDto>(change.Data);
        var displayName = dto.DisplayName is null ? null : SyncData.Text(dto.DisplayName, "displayName", DisplayNameMaxLength, allowEmpty: true);
        var educationLevel = dto.EducationLevel is null ? null : SyncData.OneOf(dto.EducationLevel, "educationLevel", EducationLevel.All);
        var explanationStyle = dto.ExplanationStyle is null ? null : SyncData.Text(dto.ExplanationStyle, "explanationStyle", ExplanationStyleMaxLength, allowEmpty: true);
        var urlAvt = dto.UrlAvt is null ? null : SyncData.Text(dto.UrlAvt, "urlAvt", UrlAvtMaxLength, allowEmpty: true);
        var level = SyncData.Range(dto.Level, "level", 1, int.MaxValue);
        var currentStreak = SyncData.Range(dto.CurrentStreak, "currentStreak", 0, int.MaxValue);
        var longestStreak = SyncData.Range(dto.LongestStreak, "longestStreak", 0, int.MaxValue);
        var updatedAt = SyncData.Time(dto.UpdatedAt, "updatedAt");

        if (change.RowVersion <= user.RowVersion)
        {
            await users.TouchAsync(userId, ct); // D1
            return SyncRules.Result(change, PushStatus.Ignored);
        }

        user.DisplayName = displayName;
        user.EducationLevel = educationLevel;
        user.ExplanationStyle = explanationStyle;
        user.Subjects = JsonSerializer.Serialize(dto.Subjects);
        user.UrlAvt = urlAvt;
        user.Level = level;
        user.CurrentStreak = currentStreak;
        user.LongestStreak = longestStreak;
        user.UpdatedAt = updatedAt;
        user.RowVersion = change.RowVersion;
        await unitOfWork.SaveChangesAsync(ct);
        return SyncRules.Result(change, PushStatus.Applied);
    }

    /// <summary>
    /// 1 mục (dòng <c>users</c> của chính người gọi) nếu <c>sync_seq &gt; after</c>; <c>uid = auth_user_id</c>.
    /// Kèm <c>email</c>, <c>totalXp</c> do server sở hữu (J3 — app chỉ đọc).
    /// </summary>
    public async Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct = default)
    {
        var user = await users.GetByIdAsync(userId, ct) ?? throw SyncRules.Forbidden();
        if (user.SyncSeq <= after) return new SyncPullResponseDto([], after, false);
        var dto = new ProfileDto(
            SyncTime.Format(user.UpdatedAt), user.DisplayName, user.EducationLevel, user.ExplanationStyle,
            user.Subjects is null ? [] : JsonSerializer.Deserialize<List<string>>(user.Subjects) ?? [],
            user.UrlAvt, user.Level, user.CurrentStreak, user.LongestStreak, user.Email, user.TotalXp);
        return new SyncPullResponseDto([new SyncItemDto(user.AuthUserId.ToString(), user.RowVersion, user.SyncSeq, dto)], user.SyncSeq, false);
    }
}
