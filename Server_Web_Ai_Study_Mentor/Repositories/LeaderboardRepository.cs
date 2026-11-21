using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class LeaderboardRepository(MentorDbContext db) : ILeaderboardRepository
{
    public Task<List<LeaderboardRow>> GetRankingAsync(DateTime fromUtc, DateTime toUtc, int top, long userId, CancellationToken ct = default) =>
        // 1 câu SQL: tổng XP tuần ⇒ ROW_NUMBER (hạng liên tiếp) ⇒ lấy top + dòng của người gọi
        db.Database.SqlQuery<LeaderboardRow>($"""
            WITH weekly AS (
                SELECT x.user_id, SUM(x.xp_amount)::bigint AS weekly_xp
                FROM xp_ledger x
                WHERE NOT x.is_deleted AND x.created_at >= {fromUtc} AND x.created_at < {toUtc}
                GROUP BY x.user_id
            ), ranked AS (
                SELECT u.user_id, u.auth_user_id, u.display_name, u.url_avt, u.level, w.weekly_xp,
                       ROW_NUMBER() OVER (ORDER BY w.weekly_xp DESC, u.level DESC, u.user_id) AS rank
                FROM weekly w JOIN users u ON u.user_id = w.user_id
                WHERE w.weekly_xp > 0 AND u.status <> {AppConstants.UserStatus.Locked}
            )
            SELECT user_id, auth_user_id, display_name, url_avt, level, weekly_xp, rank
            FROM ranked WHERE rank <= {top} OR user_id = {userId}
            ORDER BY rank
            """).ToListAsync(ct);
}
