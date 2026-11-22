using Server_Web_Ai_Study_Mentor.DTOs.Gamification;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Services;

public interface IGamificationService
{
    /// <summary>
    /// <c>GET /leaderboard</c> (05 Mục 5.8): tuần hiện tại (thứ Hai 00:00 → thứ Hai kế, giờ VN), top 50 +
    /// hạng của người gọi (không có XP tuần ⇒ <c>MyEntry = null</c>).
    /// </summary>
    Task<LeaderboardDto> GetLeaderboardAsync(long userId, CancellationToken ct = default);
}
