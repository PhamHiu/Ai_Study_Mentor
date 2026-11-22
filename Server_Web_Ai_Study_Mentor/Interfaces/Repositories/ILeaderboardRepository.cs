namespace Server_Web_Ai_Study_Mentor.Interfaces.Repositories;

/// <summary>1 dòng xếp hạng: tổng XP của user trong khoảng thời gian + hạng.</summary>
public class LeaderboardRow
{
    public long UserId { get; set; }
    public Guid AuthUserId { get; set; }
    public string? DisplayName { get; set; }
    public string? UrlAvt { get; set; }
    public int Level { get; set; }
    public long WeeklyXp { get; set; }
    public long Rank { get; set; }
}

/// <summary>Bảng xếp hạng tính từ <c>xp_ledger</c> đã backup (05 Mục 5.8). Chỉ đọc.</summary>
public interface ILeaderboardRepository
{
    /// <summary>
    /// Xếp hạng theo tổng XP (chưa xóa) có <c>created_at</c> trong [<paramref name="fromUtc"/>, <paramref name="toUtc"/>):
    /// XP giảm ⇒ level giảm ⇒ <c>user_id</c> tăng; bỏ user bị khóa. Trả <paramref name="top"/> hạng đầu
    /// + dòng của <paramref name="userId"/> (nếu có XP trong khoảng), sắp theo hạng.
    /// </summary>
    Task<List<LeaderboardRow>> GetRankingAsync(DateTime fromUtc, DateTime toUtc, int top, long userId, CancellationToken ct = default);
}
