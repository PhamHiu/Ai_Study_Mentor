using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Repositories;

/// <summary>Đọc cấu hình chung cho <c>GET /config</c> (05 Mục 5.7). Chỉ đọc, không theo dõi thay đổi.</summary>
public interface ISettingRepository
{
    /// <summary>Các dòng <c>app_settings</c> có khóa bắt đầu bằng 1 trong <paramref name="prefixes"/>.</summary>
    Task<List<AppSetting>> GetAppSettingsAsync(IReadOnlyCollection<string> prefixes, CancellationToken ct = default);

    /// <summary>Giá trị <c>config.version</c> (trigger 03 tự tăng). Chưa seed ⇒ 0.</summary>
    Task<long> GetConfigVersionAsync(CancellationToken ct = default);

    /// <summary>Danh mục <c>level_rewards</c>, sắp theo <c>level_required</c> rồi <c>reward_id</c>.</summary>
    Task<List<LevelReward>> GetLevelRewardsAsync(CancellationToken ct = default);

    /// <summary>Toàn bộ <c>ai_models</c> — để ghép <c>ai.&lt;vị trí&gt;_base_url</c> / <c>_api_key</c>.</summary>
    Task<List<AiModel>> GetAiModelsAsync(CancellationToken ct = default);
}
