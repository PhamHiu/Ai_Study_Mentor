namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>user_level_rewards</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 12). Loại đồng bộ <c>user_reward</c>.
/// UNIQUE(user_id, reward_id): 2 máy cùng mở 1 reward ⇒ server gộp theo reward (11 D3).
/// </summary>
public class UserLevelReward : ISyncRow
{
    public long Id { get; set; }
    public long UserId { get; set; }
    public long RewardId { get; set; }
    /// <summary>unclaimed | claimed (bậc: unclaimed &lt; claimed).</summary>
    public string Status { get; set; } = null!;
    public DateTime UnlockedAt { get; set; }
    public DateTime? ClaimedAt { get; set; }

    public Guid Uid { get; set; }
    public long RowVersion { get; set; }
    public long SyncSeq { get; set; }
    public bool IsDeleted { get; set; }
    public DateTime? DeletedAt { get; set; }
}
