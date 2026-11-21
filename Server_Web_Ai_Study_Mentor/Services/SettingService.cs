using System.Text.Json;
using Server_Web_Ai_Study_Mentor.DTOs.Config;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Services;

/// <summary>
/// Cấu hình cho app (05 Mục 5.7). Chỉ đọc ⇒ không cần <c>ExecuteForUserAsync</c> (L7).
/// <c>config.version</c> do trigger 03 tự tăng — service KHÔNG tự cộng.
/// </summary>
public class SettingService(ISettingRepository settings, ISyncStatsRepository syncStats) : ISettingService
{
    public async Task<ConfigResponseDto> GetConfigAsync(long userId, long? version, CancellationToken ct = default)
    {
        // Đọc version TRƯỚC settings: cấu hình đổi giữa 2 lệnh ⇒ app nhận settings mới + version cũ ⇒ lượt sau tải lại (vô hại).
        var current = await settings.GetConfigVersionAsync(ct);
        var latestSeq = await syncStats.GetLatestSeqAsync(userId, ct);
        if (version == current) return new ConfigResponseDto(false, current, latestSeq);

        var values = (await settings.GetAppSettingsAsync(AppConstants.SettingKeys.AppPrefixes, ct))
            .ToDictionary(s => s.SettingKey, s => Parse(s.SettingValue));
        await AddAiConnectionsAsync(values, ct);

        var rewards = (await settings.GetLevelRewardsAsync(ct))
            .Select(r => new LevelRewardDto(r.RewardId, r.LevelRequired, r.RewardName, r.RewardType, r.Description, r.RewardValue))
            .ToList();

        return new ConfigResponseDto(true, current, latestSeq, values, rewards);
    }

    /// <summary>
    /// <c>app_settings</c> chỉ lưu <c>ai.&lt;vị trí&gt;_provider</c> + <c>_model</c> ⇒ tra <c>ai_models</c> rồi ghép
    /// <c>_base_url</c>, <c>_api_key</c>. Không tìm thấy ⇒ chuỗi rỗng (app dùng mặc định).
    /// </summary>
    private async Task AddAiConnectionsAsync(Dictionary<string, JsonElement> values, CancellationToken ct)
    {
        var models = await settings.GetAiModelsAsync(ct);
        foreach (var slot in AppConstants.SettingKeys.AiSlots)
        {
            var provider = StringOf(values, $"ai.{slot}_provider");
            var model = StringOf(values, $"ai.{slot}_model");
            var found = models.FirstOrDefault(m => m.Provider == provider && m.Model == model);
            values[$"ai.{slot}_base_url"] = JsonSerializer.SerializeToElement(found?.BaseUrl ?? "");
            values[$"ai.{slot}_api_key"] = JsonSerializer.SerializeToElement(found?.ApiKey ?? "");
        }
    }

    private static JsonElement Parse(string json)
    {
        using var doc = JsonDocument.Parse(json);
        return doc.RootElement.Clone();
    }

    private static string? StringOf(Dictionary<string, JsonElement> values, string key) =>
        values.TryGetValue(key, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() : null;
}
