namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>feedback</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 15). Loại đồng bộ <c>feedback</c>:
/// app tạo, <c>status</c> / <c>admin_note</c> do Admin sở hữu.
/// </summary>
public class Feedback : ISyncRow
{
    public long Id { get; set; }
    public long UserId { get; set; }
    /// <summary>suggestion | bug | feature | ai_answer.</summary>
    public string Category { get; set; } = null!;
    public string Content { get; set; } = null!;
    /// <summary>new | processing | done.</summary>
    public string Status { get; set; } = null!;
    public string? AdminNote { get; set; }
    public DateTime CreatedAt { get; set; }
    public DateTime UpdatedAt { get; set; }

    public Guid Uid { get; set; }
    public long RowVersion { get; set; }
    public long SyncSeq { get; set; }
    public bool IsDeleted { get; set; }
    public DateTime? DeletedAt { get; set; }
}
