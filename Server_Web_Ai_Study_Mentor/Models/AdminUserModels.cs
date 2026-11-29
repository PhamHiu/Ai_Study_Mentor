namespace Server_Web_Ai_Study_Mentor.Models;

public record AdminUserRow(long Id, string Name, string? Email, string? Level, int LevelNum, long Xp, int AskedToday, DateTime? LastActive, string Status);

public record AdminUserList(List<AdminUserRow> Rows, int Page, int Pages, int Total, string? Q, string Status, bool Live, string? Notice)
{
    public static AdminUserList Empty(string notice) => new([], 1, 1, 0, null, "all", false, notice);
}

public record AdminUserDetail(
    long Id, string Name, string? Email, string? AuthId, string? Level, int LevelNum, long Xp,
    string? Subjects, string? Style, string Status, DateTime CreatedAt, DateTime UpdatedAt, bool HasFcm,
    int Conversations, int Questions, int Games, int AskedToday, int ChatQuota, decimal CostMonth,
    bool Live, string? Notice)
{
    public static AdminUserDetail Empty(string notice) =>
        new(0, "—", null, null, null, 0, 0, null, null, "active", DateTime.UtcNow, DateTime.UtcNow, false, 0, 0, 0, 0, 30, 0, false, notice);
}
