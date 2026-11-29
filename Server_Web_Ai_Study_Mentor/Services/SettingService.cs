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
        // AI qua server (SA-M6): khóa AI + base_url KHÔNG xuống app — app gọi POST /api/v1/ai/*

        var rewards = (await settings.GetLevelRewardsAsync(ct))
            .Select(r => new LevelRewardDto(r.RewardId, r.LevelRequired, r.RewardName, r.RewardType, r.Description, r.RewardValue))
            .ToList();

        return new ConfigResponseDto(true, current, latestSeq, values, rewards);
    }

    private static JsonElement Parse(string json)
    {
        using var doc = JsonDocument.Parse(json);
        return doc.RootElement.Clone();
    }
}
