namespace Server_Web_Ai_Study_Mentor.DTOs.Config;

/// <summary>
/// 1 phần thưởng trong danh mục <c>level_rewards</c> (<c>GET /config</c>) — khớp app <c>dto/config/LevelRewardDto.kt</c>.
/// <c>RewardValue</c> nullable như app (cột NOT NULL nên server luôn có giá trị). <c>RewardType</c>: avatar | theme | badge.
/// </summary>
public record LevelRewardDto(
    long RewardId,
    int LevelRequired,
    string RewardName,
    string RewardType,
    string? Description = null,
    string? RewardValue = null);
