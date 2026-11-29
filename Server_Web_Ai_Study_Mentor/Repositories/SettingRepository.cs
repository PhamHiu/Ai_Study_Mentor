using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class SettingRepository(MentorDbContext db) : ISettingRepository
{
    public async Task<List<AppSetting>> GetAppSettingsAsync(IReadOnlyCollection<string> prefixes, CancellationToken ct = default)
    {
        // app_settings chỉ vài chục dòng ⇒ đọc hết rồi lọc tiền tố trong bộ nhớ
        var all = await db.AppSettings.AsNoTracking().ToListAsync(ct);
        return all.Where(s => prefixes.Any(p => s.SettingKey.StartsWith(p, StringComparison.Ordinal))).ToList();
    }

    public async Task<long> GetConfigVersionAsync(CancellationToken ct = default)
    {
        var value = await db.AppSettings.AsNoTracking()
            .Where(s => s.SettingKey == AppConstants.SettingKeys.ConfigVersion)
            .Select(s => s.SettingValue)
            .FirstOrDefaultAsync(ct);
        return value is null ? 0 : long.Parse(value);
    }

    public Task<List<LevelReward>> GetLevelRewardsAsync(CancellationToken ct = default) =>
        db.LevelRewards.AsNoTracking().OrderBy(r => r.LevelRequired).ThenBy(r => r.RewardId).ToListAsync(ct);

    public Task<List<AiModel>> GetAiModelsAsync(CancellationToken ct = default) =>
        db.AiModels.AsNoTracking().ToListAsync(ct);

    public Task<AiModel?> FindAiModelAsync(long modelId, CancellationToken ct = default) =>
        db.AiModels.FirstOrDefaultAsync(m => m.ModelId == modelId, ct);

    public void AddAiModel(AiModel model) => db.AiModels.Add(model);

    public Task<AppSetting?> FindAppSettingAsync(string key, CancellationToken ct = default) =>
        db.AppSettings.FirstOrDefaultAsync(s => s.SettingKey == key, ct);

    public void AddAppSetting(AppSetting setting) => db.AppSettings.Add(setting);
}
