using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class UserRewardRepository(MentorDbContext db) : IUserRewardRepository
{
    public Task<UserLevelReward?> GetByRewardAsync(long userId, long rewardId, CancellationToken ct = default) =>
        db.UserLevelRewards.FirstOrDefaultAsync(r => r.UserId == userId && r.RewardId == rewardId, ct);
}
