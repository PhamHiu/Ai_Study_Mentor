using System.Text.Json;
using Server_Web_Ai_Study_Mentor.DTOs.Ai;
using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Integrations;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Services.Sync;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services.Ai;

/// <summary>
/// Xem <see cref="IAiProxyService"/>. Thứ tự: kiểm request ⇒ quota (giờ VN) ⇒ vị trí AI có khóa ⇒ gọi primary ⇒ lỗi ⇒ fallback.
/// Mỗi lần gọi ghi 1 dòng <c>ai_usage_logs</c> (success / error, <c>model_id</c>, <c>cost_usd</c>) qua <c>ExecuteForUserAsync</c> (L7)
/// ⇒ trigger cấp <c>sync_seq</c> ⇒ app pull. Từ khóa cấm vẫn kiểm ở app (chỉ app biết câu hỏi gốc trong prompt).
/// </summary>
public class AiProxyService(
    ISettingRepository settings,
    IAiUsageRepository usageCounts,
    ISyncRowRepository<AiUsageLog> usages,
    IUnitOfWork unitOfWork,
    IAiClient client,
    AiKeyProtector keys,
    AiProviderHealth health,
    TimeProvider time) : IAiProxyService
{
    public const int DefaultMaxTokens = 2048;
    public const int MaxTokensCap = 4096;
    private const string Success = "success";
    private const string Error = "error";
    private const string UnavailableMessage = "Dịch vụ AI đang tạm thời gián đoạn, vui lòng thử lại sau.";
    private const string PaymentMessage = "Dịch vụ AI tạm ngừng do khóa AI hết hạn mức thanh toán. Vui lòng liên hệ quản trị viên.";

    /// <summary>Vị trí AI đã ghép đủ + dòng <c>ai_models</c> (lấy <c>model_id</c>, giá).</summary>
    private sealed record Slot(AiTarget Target, AiModel Model);

    public async Task ChatAsync(long userId, AiChatRequestDto request, IAiStreamWriter writer, CancellationToken ct)
    {
        var call = Validate(request);
        Guid? group = request.GroupUid is null ? null : Guid.Parse(request.GroupUid);

        var config = await ReadConfigAsync(ct);
        // Gọi phụ (assist) không tính lượt — giữ hành vi app cũ
        if (request.Feature != AiFeature.Assist && !await IsExistingGroupAsync(userId, group, ct))
            await CheckQuotaAsync(userId, request.Feature, config, ct);

        var models = await settings.GetAiModelsAsync(ct);
        var slots = (request.PreferFallback ? ["fallback"] : new[] { "primary", "fallback" })
            .Select(s => ResolveSlot(s, config, models)).OfType<Slot>().ToList();
        if (slots.Count == 0) throw new AppException(503, ErrorCodes.AiUnavailable, "Chưa cấu hình khóa AI.");

        var paymentFailed = false;
        foreach (var slot in slots)
        {
            var key = AiProviderHealth.KeyFor(slot.Target.Provider, slot.Target.Model);
            if (health.BlockedStatus(key) is { } blockedBy)
            {
                paymentFailed |= blockedBy == 402;
                continue;
            }

            var sentText = false;
            var result = await client.StreamChatAsync(slot.Target, call, async d => { sentText = true; await writer.DeltaAsync(d); }, ct);
            if (result.Success)
            {
                var log = await WriteLogAsync(userId, request.Feature, slot, result, group, ct);
                await writer.DoneAsync(new AiChatDoneDto(result.Text, log.Uid.ToString(), ToDto(log)));
                return;
            }

            await WriteLogAsync(userId, request.Feature, slot, result, null, ct);
            if (AiProviderHealth.BlockFor(result.HttpStatus) is { } duration) health.Block(key, duration, result.HttpStatus!.Value);
            paymentFailed |= result.HttpStatus == 402;
            if (sentText) await writer.RestartAsync();
        }

        await writer.ErrorAsync(paymentFailed ? ErrorCodes.PaymentRequired : ErrorCodes.AiUnavailable,
            paymentFailed ? PaymentMessage : UnavailableMessage);
    }

    public async Task<AiImageResultDto> ImageAsync(long userId, AiImageRequestDto request, CancellationToken ct)
    {
        if (string.IsNullOrWhiteSpace(request.Prompt)) throw Invalid("Thiếu mô tả ảnh.");

        var slot = ResolveSlot("image", await ReadConfigAsync(ct), await settings.GetAiModelsAsync(ct))
            ?? throw new AppException(503, ErrorCodes.AiUnavailable, "Chưa cấu hình khóa tạo ảnh.");

        var result = await client.GenerateImageAsync(slot.Target, request.Prompt, ct);
        var log = await WriteLogAsync(userId, AiFeature.ImageGen, slot, result, null, ct);
        if (!result.Success)
            throw result.HttpStatus == 402
                ? new AppException(503, ErrorCodes.PaymentRequired, PaymentMessage)
                : new AppException(503, ErrorCodes.AiUnavailable, "Tạo ảnh lỗi, vui lòng thử lại sau.");
        return new AiImageResultDto(result.Text, log.Uid.ToString(), ToDto(log));
    }

    // ── Kiểm request ──

    private static AiChatCall Validate(AiChatRequestDto r)
    {
        if (!AiFeature.Chatable.Contains(r.Feature)) throw Invalid("feature không hợp lệ");
        if (string.IsNullOrWhiteSpace(r.UserPrompt)) throw Invalid("Thiếu nội dung câu hỏi.");
        if (r.GroupUid is not null && !Guid.TryParse(r.GroupUid, out _)) throw Invalid("groupUid không hợp lệ");

        var hasMime = !string.IsNullOrEmpty(r.AttachmentMimeType);
        var hasData = !string.IsNullOrEmpty(r.AttachmentBase64);
        if (hasMime != hasData) throw Invalid("Tệp đính kèm thiếu kiểu hoặc dữ liệu.");
        if (hasMime)
        {
            if (!r.AttachmentMimeType!.StartsWith("image/", StringComparison.Ordinal)) throw Invalid("Chỉ nhận ảnh đính kèm.");
            try { Convert.FromBase64String(r.AttachmentBase64!); }
            catch (FormatException) { throw Invalid("Ảnh đính kèm không đúng base64."); }
        }

        var maxTokens = Math.Clamp(r.MaxOutputTokens ?? DefaultMaxTokens, 1, MaxTokensCap);
        return new AiChatCall(r.SystemPrompt ?? "", r.UserPrompt, hasMime ? r.AttachmentMimeType : null, hasData ? r.AttachmentBase64 : null, maxTokens);
    }

    private static AppException Invalid(string message) => new(400, ErrorCodes.Validation, message);

    // ── Cấu hình + quota ──

    /// <summary>Khóa <c>ai.*</c> + <c>quota.*</c> ⇒ giá trị JSON đã giải.</summary>
    private async Task<Dictionary<string, JsonElement>> ReadConfigAsync(CancellationToken ct) =>
        (await settings.GetAppSettingsAsync(["ai.", "quota."], ct)).ToDictionary(s => s.SettingKey, s => JsonDocument.Parse(s.SettingValue).RootElement.Clone());

    /// <summary>Lô sau của 1 nhóm (đã có dòng success của chính user) ⇒ không tính lượt mới.</summary>
    private async Task<bool> IsExistingGroupAsync(long userId, Guid? group, CancellationToken ct) =>
        group is { } g && await usages.GetByUidAsync(g, ct) is { } row && row.UserId == userId && row.Status == Success;

    private async Task CheckQuotaAsync(long userId, string feature, Dictionary<string, JsonElement> config, CancellationToken ct)
    {
        // Giữ hành vi app: chỉ `game` theo quota.game_per_day; còn lại (kể cả practice) theo quota.chat_per_day
        var (features, key, fallback) = feature == AiFeature.Game
            ? (AiFeature.GameQuota, AiProxy.QuotaGameKey, AiProxy.DefaultGamePerDay)
            : (AiFeature.ChatQuota, AiProxy.QuotaChatKey, AiProxy.DefaultChatPerDay);
        var limit = config.TryGetValue(key, out var v) && v.ValueKind == JsonValueKind.Number ? v.GetInt32() : fallback;

        var used = await usageCounts.CountSuccessSinceAsync(userId, features, VietnamTodayStartUtc(), ct);
        if (used >= limit)
            throw new AppException(429, ErrorCodes.QuotaExceeded, $"Đã dùng hết {used}/{limit} lượt hôm nay. Lượt mới sẽ mở lại lúc 00:00.");
    }

    private DateTime VietnamTodayStartUtc()
    {
        var vn = time.GetUtcNow().UtcDateTime + VietnamTime.Offset;
        return DateTime.SpecifyKind(vn.Date - VietnamTime.Offset, DateTimeKind.Utc);
    }

    /// <summary><c>ai.&lt;vị trí&gt;_provider/_model</c> ⇒ dòng <c>ai_models</c> ⇒ giải mã khóa. Thiếu dòng / khóa ⇒ null (bỏ vị trí).</summary>
    private Slot? ResolveSlot(string slot, Dictionary<string, JsonElement> config, List<AiModel> models)
    {
        string? Str(string k) => config.TryGetValue(k, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() : null;
        var provider = Str($"ai.{slot}_provider");
        var model = Str($"ai.{slot}_model");
        var row = models.FirstOrDefault(m => m.Provider == provider && m.Model == model);
        if (row is null) return null;
        var apiKey = keys.Unprotect(row.ApiKey);
        return apiKey.Length == 0 ? null : new Slot(new AiTarget(row.Provider, row.Model, row.BaseUrl, apiKey), row);
    }

    // ── Ghi log ──

    /// <summary>
    /// 1 dòng log / lần gọi. Thành công có <paramref name="group"/> ⇒ dòng <c>uid = group</c>: chưa có thì thêm, có rồi (của chính user)
    /// thì cộng token — các lô song song nối nhau nhờ khóa theo user của <c>ExecuteForUserAsync</c>.
    /// </summary>
    private Task<AiUsageLog> WriteLogAsync(long userId, string feature, Slot slot, AiCallResult result, Guid? group, CancellationToken ct) =>
        unitOfWork.ExecuteForUserAsync(userId, async () =>
        {
            // Bỏ bản đã đọc TRƯỚC khi khóa (IsExistingGroupAsync): EF giữ giá trị cũ ⇒ lô song song ghi đè token của nhau
            unitOfWork.ClearChanges();
            AiUsageLog? row = null;
            if (result.Success && group is { } g)
            {
                var existing = await usages.GetByUidAsync(g, ct);
                if (existing is not null && existing.UserId == userId && existing.Status == Success) row = existing;
                else if (existing is null) row = NewLog(g);
            }
            if (row is null) row = NewLog(Guid.NewGuid());
            else if (row.Id != 0)
            {
                row.InputTokens += result.InputTokens;
                row.OutputTokens += result.OutputTokens;
                row.CostUsd = Cost(row.InputTokens, row.OutputTokens, slot.Model);
            }
            await unitOfWork.SaveChangesAsync(ct);
            return row;

            AiUsageLog NewLog(Guid uid)
            {
                var log = new AiUsageLog
                {
                    Uid = uid,
                    UserId = userId,
                    RowVersion = 1,
                    ModelId = slot.Model.ModelId,
                    Feature = feature,
                    Provider = slot.Target.Provider,
                    Model = slot.Target.Model,
                    InputTokens = result.InputTokens,
                    OutputTokens = result.OutputTokens,
                    CostUsd = Cost(result.InputTokens, result.OutputTokens, slot.Model),
                    Status = result.Success ? Success : Error,
                    ErrorMessage = result.Success ? null : result.Error,
                    CreatedAt = time.GetUtcNow().UtcDateTime,
                };
                usages.Add(log);
                return log;
            }
        }, ct);

    /// <summary>Giống <c>AiUsageSyncHandler</c>: input × giá/1M + output × giá/1M, làm tròn 5 số.</summary>
    private static decimal Cost(int input, int output, AiModel m) =>
        Math.Round((input * m.InputPricePer1M + output * m.OutputPricePer1M) / 1_000_000m, 5);

    private static AiUsageLogDto ToDto(AiUsageLog x) =>
        new(x.Feature, x.Provider, x.Model, x.Status, SyncTime.Format(x.CreatedAt), x.InputTokens, x.OutputTokens, x.ErrorMessage);
}
