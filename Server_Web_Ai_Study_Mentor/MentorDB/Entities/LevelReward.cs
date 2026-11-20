namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>level_rewards</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 11): danh mục phần thưởng do Admin quản lý,
/// trả cho app qua <c>GET /config</c> (không đồng bộ push / pull).
/// </summary>
public class LevelReward
{
    public long RewardId { get; set; }
    public int LevelRequired { get; set; }
    public string RewardName { get; set; } = null!;
    public string? Description { get; set; }
    /// <summary>avatar | theme | badge (giá trị app đang dùng).</summary>
    public string RewardType { get; set; } = null!;
    public string RewardValue { get; set; } = null!;
    /// <summary>NULL = không giới hạn.</summary>
    public int? QuantityRemaining { get; set; }
    public DateTime CreatedAt { get; set; }
}
