using System.Text.Json;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Models;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services;

/// <summary>Xem <see cref="IAiConfigService"/>. Không phải dữ liệu của 1 học sinh ⇒ không cần <c>ExecuteForUserAsync</c> (L7).</summary>
public class AiConfigService(ISettingRepository settings, IUnitOfWork unitOfWork, AiKeyProtector keys, TimeProvider time) : IAiConfigService
{
    public async Task<AiConfigViewModel> GetAsync(CancellationToken ct = default)
    {
        var models = (await settings.GetAiModelsAsync(ct)).OrderBy(m => m.Provider).ThenBy(m => m.Model).ToList();
        var config = (await settings.GetAppSettingsAsync(["ai."], ct)).ToDictionary(s => s.SettingKey, s => s.SettingValue);
        string? Str(string key) => config.TryGetValue(key, out var v) ? JsonSerializer.Deserialize<string>(v) : null;

        return new AiConfigViewModel
        {
            Models = models.Select(m => new AiModelRowViewModel(m.ModelId, m.Provider, m.Model, m.BaseUrl,
                AiKeyProtector.Mask(keys.Unprotect(m.ApiKey)), m.InputPricePer1M, m.OutputPricePer1M)).ToList(),
            Slots = SettingKeys.AiSlots.ToDictionary(slot => slot, slot =>
                models.FirstOrDefault(m => m.Provider == Str($"ai.{slot}_provider") && m.Model == Str($"ai.{slot}_model"))?.ModelId),
        };
    }

    public async Task<AiModelFormViewModel?> GetFormAsync(long modelId, CancellationToken ct = default) =>
        await settings.FindAiModelAsync(modelId, ct) is { } m
            ? new AiModelFormViewModel
            {
                ModelId = m.ModelId, Provider = m.Provider, Model = m.Model, BaseUrl = m.BaseUrl,
                InputPricePer1M = m.InputPricePer1M, OutputPricePer1M = m.OutputPricePer1M,
                MaskedKey = AiKeyProtector.Mask(keys.Unprotect(m.ApiKey)),
            }
            : null;

    public async Task<long> SaveModelAsync(AiModelFormViewModel form, CancellationToken ct = default)
    {
        var provider = form.Provider?.Trim() ?? "";
        var model = form.Model?.Trim() ?? "";
        var baseUrl = form.BaseUrl?.Trim() ?? "";
        if (provider.Length is 0 or > 20) throw Invalid("Provider phải có 1–20 ký tự.");
        if (model.Length is 0 or > 60) throw Invalid("Model phải có 1–60 ký tự.");
        if (!Uri.TryCreate(baseUrl, UriKind.Absolute, out var uri) || uri.Scheme is not ("http" or "https") || baseUrl.Length > 500)
            throw Invalid("Base URL phải là địa chỉ http(s) đầy đủ, vd https://api.vilao.ai/v1.");
        if (form.InputPricePer1M < 0 || form.OutputPricePer1M < 0) throw Invalid("Giá phải ≥ 0.");

        var all = await settings.GetAiModelsAsync(ct);
        if (all.Any(m => m.Provider == provider && m.Model == model && m.ModelId != form.ModelId))
            throw Invalid($"Đã có model {provider} / {model}.");

        AiModel row;
        if (form.ModelId is { } id)
        {
            row = await settings.FindAiModelAsync(id, ct) ?? throw Invalid("Model không tồn tại.");
        }
        else
        {
            row = new AiModel();
            settings.AddAiModel(row);
        }
        row.Provider = provider;
        row.Model = model;
        row.BaseUrl = baseUrl;
        row.InputPricePer1M = form.InputPricePer1M;
        row.OutputPricePer1M = form.OutputPricePer1M;
        if (!string.IsNullOrWhiteSpace(form.ApiKey)) row.ApiKey = keys.Protect(form.ApiKey);

        await unitOfWork.SaveChangesAsync(ct);
        return row.ModelId;
    }

    public async Task SetSlotsAsync(long adminId, AiSlotsFormViewModel form, CancellationToken ct = default)
    {
        var models = await settings.GetAiModelsAsync(ct);
        foreach (var (slot, id) in new[] { ("primary", form.Primary), ("fallback", form.Fallback), ("image", form.Image) })
        {
            if (id is null) continue;
            var m = models.FirstOrDefault(x => x.ModelId == id) ?? throw Invalid($"Model đã chọn cho vị trí {slot} không tồn tại.");
            await SetAsync($"ai.{slot}_provider", m.Provider, adminId, ct);
            await SetAsync($"ai.{slot}_model", m.Model, adminId, ct);
        }
        await unitOfWork.SaveChangesAsync(ct);
    }

    private async Task SetAsync(string key, string value, long adminId, CancellationToken ct)
    {
        var row = await settings.FindAppSettingAsync(key, ct);
        if (row is null)
        {
            row = new AppSetting { SettingKey = key };
            settings.AddAppSetting(row);
        }
        row.SettingValue = JsonSerializer.Serialize(value);
        row.UpdatedBy = adminId;
        row.UpdatedAt = time.GetUtcNow().UtcDateTime;
    }

    private static AppException Invalid(string message) => new(400, ErrorCodes.Validation, message);
}
