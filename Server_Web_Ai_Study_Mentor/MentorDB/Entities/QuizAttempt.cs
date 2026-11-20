namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>quiz_attempts</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 8). Loại đồng bộ <c>attempt</c> (kèm quiz_answers).
/// Không có <c>xp_earned</c> (chỉ có ở app).
/// </summary>
public class QuizAttempt : ISyncRow
{
    public long AttemptId { get; set; }
    public long QuizId { get; set; }
    public long UserId { get; set; }
    /// <summary>IN_PROGRESS | DONE (app chỉ gửi DONE).</summary>
    public string Status { get; set; } = null!;
    /// <summary>Điểm app chấm — server không chấm lại.</summary>
    public decimal? Score { get; set; }
    public bool IsXpRewarded { get; set; }
    /// <summary>= uid; UNIQUE(user_id, request_id).</summary>
    public Guid RequestId { get; set; }
    public DateTime StartedAt { get; set; }
    public DateTime? CompletedAt { get; set; }

    public Guid Uid { get; set; }
    public long RowVersion { get; set; }
    public long SyncSeq { get; set; }
    public bool IsDeleted { get; set; }
    public DateTime? DeletedAt { get; set; }
}
