using Server_Web_Ai_Study_Mentor.DTOs.Gamification;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.Services.Sync;

namespace Server_Web_Ai_Study_Mentor.Services;

/// <summary>Bảng xếp hạng tuần (05 Mục 5.8). Chỉ đọc; app hiện ngay, không lưu Room.</summary>
public class GamificationService(ILeaderboardRepository leaderboard, TimeProvider time) : IGamificationService
{
    public const int TopCount = 50;
    /// <summary>Giờ Việt Nam cố định UTC+7 (không đổi giờ mùa hè) — không phụ thuộc múi giờ của máy chủ.</summary>
    public static readonly TimeSpan VietnamOffset = TimeSpan.FromHours(7);

    public async Task<LeaderboardDto> GetLeaderboardAsync(long userId, CancellationToken ct = default)
    {
        var (start, end) = CurrentWeekUtc(time.GetUtcNow().UtcDateTime);
        var rows = await leaderboard.GetRankingAsync(start, end, TopCount, userId, ct);

        var entries = rows.Where(r => r.Rank <= TopCount).Select(ToDto).ToList();
        var mine = rows.FirstOrDefault(r => r.UserId == userId);
        return new LeaderboardDto(SyncTime.Format(start), SyncTime.Format(end), entries, mine is null ? null : ToDto(mine));
    }

    /// <summary>Thứ Hai 00:00 giờ VN của tuần chứa <paramref name="nowUtc"/> ⇒ [start, start + 7 ngày), dạng UTC.</summary>
    public static (DateTime Start, DateTime End) CurrentWeekUtc(DateTime nowUtc)
    {
        var vn = nowUtc + VietnamOffset;
        var mondayVn = vn.Date.AddDays(-(((int)vn.DayOfWeek + 6) % 7));
        var start = DateTime.SpecifyKind(mondayVn - VietnamOffset, DateTimeKind.Utc);
        return (start, start.AddDays(7));
    }

    private static LeaderboardEntryDto ToDto(LeaderboardRow r) =>
        new(r.AuthUserId.ToString(), r.DisplayName, r.UrlAvt, (int)r.Rank, r.WeeklyXp, r.Level);
}
