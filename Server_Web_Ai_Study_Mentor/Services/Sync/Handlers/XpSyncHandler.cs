using System.Text.Json;
using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services.Sync.Handlers;

/// <summary>
/// <c>xp</c> — sổ XP, chỉ thêm. Thêm / xóa xong ⇒ <c>users.total_xp = SUM(xp_ledger)</c> cùng transaction (11 Mục 2.6).
/// Server không tính lại XP; chỉ chặn giá trị vô lý (D7c): <c>1 ≤ xpAmount ≤ giới hạn</c> theo <c>app_settings</c>.
/// </summary>
public class XpSyncHandler(
    ISyncRowRepository<XpLedger> ledger,
    ISettingRepository settings,
    IUserRepository users,
    IUnitOfWork unitOfWork) : ISyncHandler
{
    public const string StageRewardKey = "xp.stage_reward";
    public const string MaxQuestionsKey = "game.max_questions";
    /// <summary>= app <c>AppConstants.Xp.PRACTICE_PER_CORRECT</c>: XP PRACTICE = 5 × số câu đúng.</summary>
    public const int PracticeXpPerCorrect = 5;
    /// <summary>Mặc định khi thiếu setting (= seed <c>02</c>): max(20, 40, 60, 50) và 5 × 20.</summary>
    public const int DefaultMaxXp = 100;

    public string Entity => SyncEntity.Xp;

    public async Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct = default)
    {
        var uid = Guid.Parse(change.Uid);
        var row = await ledger.GetByUidAsync(uid, ct);
        if (row != null && row.UserId != userId) throw SyncRules.Forbidden();

        if (change.Deleted)
        {
            if (row == null || row.IsDeleted) return SyncRules.Result(change, PushStatus.Ignored);
            ledger.SoftDelete(row, change.RowVersion);
            await unitOfWork.SaveChangesAsync(ct);
            await users.RecalculateTotalXpAsync(userId, ct);
            return SyncRules.Result(change, PushStatus.Applied);
        }

        var dto = SyncData.Parse<XpEntryDto>(change.Data);
        var sourceType = SyncData.OneOf(dto.SourceType, "sourceType", XpSourceType.All);
        var sourceRefUid = SyncData.Uid(dto.SourceRefUid, "sourceRefUid");
        var xpAmount = SyncData.Range(dto.XpAmount, "xpAmount", 1, await MaxXpAsync(ct));
        var createdAt = SyncData.Time(dto.CreatedAt, "createdAt");

        if (row != null)
        {
            await ledger.TouchAsync(uid, ct); // chỉ thêm ⇒ IGNORED + chạm (D1, D5)
            return SyncRules.Result(change, PushStatus.Ignored);
        }

        ledger.Add(new XpLedger
        {
            Uid = uid,
            UserId = userId,
            RowVersion = change.RowVersion,
            SourceType = sourceType,
            SourceRefUid = sourceRefUid,
            XpAmount = xpAmount,
            CreatedAt = createdAt,
        });
        await unitOfWork.SaveChangesAsync(ct);
        await users.RecalculateTotalXpAsync(userId, ct);
        return SyncRules.Result(change, PushStatus.Applied);
    }

    /// <summary>
    /// 1 dòng XP lớn nhất hợp lệ = max(max(<c>xp.stage_reward</c>), 5 × <c>game.max_questions</c>):
    /// QUIZ ≤ XP màn; PRACTICE = 5 × số câu đúng ≤ 5 × số câu tối đa.
    /// </summary>
    private async Task<int> MaxXpAsync(CancellationToken ct)
    {
        var values = (await settings.GetAppSettingsAsync([StageRewardKey, MaxQuestionsKey], ct))
            .ToDictionary(s => s.SettingKey, s => s.SettingValue);
        try
        {
            var stage = values.TryGetValue(StageRewardKey, out var sr) ? JsonSerializer.Deserialize<int[]>(sr) ?? [] : [];
            int? maxQuestions = values.TryGetValue(MaxQuestionsKey, out var mq) ? JsonSerializer.Deserialize<int>(mq) : null;
            if (stage.Length == 0 && maxQuestions is null) return DefaultMaxXp;
            return Math.Max(stage.DefaultIfEmpty(0).Max(), PracticeXpPerCorrect * (maxQuestions ?? 0));
        }
        catch (JsonException)
        {
            return DefaultMaxXp; // Admin nhập sai kiểu ⇒ không chặn nhầm dữ liệu thật
        }
    }

    public async Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct = default) =>
        SyncPage<XpLedger>.From(await ledger.GetPageAsync(x => x.UserId == userId, after, limit + 1, ct), limit)
            .ToResponse(after, x => x.SyncSeq, rows => rows.Select(x => SyncRules.Item(x, () =>
                new XpEntryDto(x.SourceType, x.SourceRefUid.ToString(), x.XpAmount, SyncTime.Format(x.CreatedAt)))));
}
