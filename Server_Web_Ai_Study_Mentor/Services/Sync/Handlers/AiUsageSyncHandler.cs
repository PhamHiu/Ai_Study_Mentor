using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services.Sync.Handlers;

/// <summary>
/// <c>ai_usage</c> — nhật ký gọi AI, chỉ thêm. Tra (<c>provider</c>, <c>model</c>) trong <c>ai_models</c> ⇒ <c>model_id</c> +
/// <c>cost_usd = input × input_price / 10⁶ + output × output_price / 10⁶</c>; không có ⇒ <c>model_id = NULL</c>, cost 0
/// (vẫn APPLIED — kế hoạch S4.4 #7, 05 Mục 5.7).
/// </summary>
public class AiUsageSyncHandler(
    ISyncRowRepository<AiUsageLog> usages,
    ISettingRepository settings,
    IUnitOfWork unitOfWork) : ISyncHandler
{
    /// <summary>App ghi <c>success</c> / <c>error</c>; <c>timeout</c> theo 10_Co_So_Du_Lieu.</summary>
    public static readonly string[] Statuses = ["success", "error", "timeout"];
    public const int ProviderMaxLength = 20;
    public const int ModelMaxLength = 60;

    public string Entity => SyncEntity.AiUsage;

    public async Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct = default)
    {
        var uid = Guid.Parse(change.Uid);
        var row = await usages.GetByUidAsync(uid, ct);
        if (row != null && row.UserId != userId) throw SyncRules.Forbidden();

        if (change.Deleted)
        {
            if (row == null || row.IsDeleted) return SyncRules.Result(change, PushStatus.Ignored);
            usages.SoftDelete(row, change.RowVersion);
            await unitOfWork.SaveChangesAsync(ct);
            return SyncRules.Result(change, PushStatus.Applied);
        }

        var dto = SyncData.Parse<AiUsageLogDto>(change.Data);
        var feature = SyncData.OneOf(dto.Feature, "feature", AiFeature.All);
        var provider = SyncData.Text(dto.Provider, "provider", ProviderMaxLength);
        var model = SyncData.Text(dto.Model, "model", ModelMaxLength);
        var status = SyncData.OneOf(dto.Status, "status", Statuses);
        var inputTokens = SyncData.Range(dto.InputTokens, "inputTokens", 0, int.MaxValue);
        var outputTokens = SyncData.Range(dto.OutputTokens, "outputTokens", 0, int.MaxValue);
        var createdAt = SyncData.Time(dto.CreatedAt, "createdAt");

        if (row != null)
        {
            await usages.TouchAsync(uid, ct); // chỉ thêm ⇒ IGNORED + chạm (D1, D5)
            return SyncRules.Result(change, PushStatus.Ignored);
        }

        var aiModel = (await settings.GetAiModelsAsync(ct)).FirstOrDefault(m => m.Provider == provider && m.Model == model);
        var cost = aiModel == null
            ? 0m
            : feature == Helpers.AppConstants.AiFeature.ImageGeneration
                ? Math.Round(aiModel.PricePerRequest, 5) // API tạo ảnh: mỗi lần tạo = 1 đơn giá, không theo token
                : Math.Round((inputTokens * aiModel.InputPricePer1M + outputTokens * aiModel.OutputPricePer1M) / 1_000_000m, 5);

        usages.Add(new AiUsageLog
        {
            Uid = uid,
            UserId = userId,
            RowVersion = change.RowVersion,
            ModelId = aiModel?.ModelId,
            KeyRef = dto.KeyRef is { Length: 16 } key && key.All(char.IsAsciiHexDigit) ? key.ToLowerInvariant() : null,
            QuotaGroup = dto.QuotaGroup,
            Feature = feature,
            Provider = provider,
            Model = model,
            InputTokens = inputTokens,
            OutputTokens = outputTokens,
            CostUsd = cost,
            Status = status,
            ErrorMessage = dto.ErrorMessage,
            CreatedAt = createdAt,
        });
        await unitOfWork.SaveChangesAsync(ct);
        return SyncRules.Result(change, PushStatus.Applied);
    }

    /// <summary>Chỉ <c>AppConstants.Sync.AiUsagePullDays</c> (2) ngày gần nhất — lọc SAU khi quét (P1: con trỏ vẫn đi qua dòng cũ).</summary>
    public async Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct = default)
    {
        var since = DateTime.UtcNow.AddDays(-Helpers.AppConstants.Sync.AiUsagePullDays);
        return SyncPage<AiUsageLog>.From(await usages.GetPageAsync(x => x.UserId == userId, after, limit + 1, ct), limit)
            .ToResponse(after, x => x.SyncSeq, rows => rows.Where(x => x.CreatedAt >= since).Select(x => SyncRules.Item(x, () =>
                new AiUsageLogDto(x.Feature, x.Provider, x.Model, x.Status, SyncTime.Format(x.CreatedAt), x.InputTokens, x.OutputTokens, x.ErrorMessage, x.KeyRef, x.QuotaGroup))));
    }
}
