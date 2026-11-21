using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Repositories;

/// <summary>Truy vấn riêng của <c>user_level_rewards</c> khi nhận push (thao tác chung ở <see cref="ISyncRowRepository{T}"/>).</summary>
public interface IUserRewardRepository
{
    /// <summary>Dòng của user cho 1 reward (UNIQUE <c>user_id, reward_id</c>) — có theo dõi thay đổi; dùng khi 2 máy tạo 2 <c>uid</c>.</summary>
    Task<UserLevelReward?> GetByRewardAsync(long userId, long rewardId, CancellationToken ct = default);
}
