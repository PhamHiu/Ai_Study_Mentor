namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>sync_logs</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 18; 11 Mục 2.4): 1 dòng / request push, chỉ để Admin xem,
/// không chặn trùng, giữ 30 ngày (<c>SyncLogCleanupJob</c>).
/// </summary>
public class SyncLog
{
    public long Id { get; set; }
    public long UserId { get; set; }
    public int ItemCount { get; set; }
    public int AppliedCount { get; set; }
    public int IgnoredCount { get; set; }
    public int RetryCount { get; set; }
    public int RejectedCount { get; set; }
    /// <summary>jsonb — mục RETRY / REJECTED (entity, uid, status, errorCode); NULL khi không có lỗi.</summary>
    public string? Errors { get; set; }
    public int HttpStatus { get; set; }
    public int DurationMs { get; set; }
    public DateTime CreatedAt { get; set; }
}
