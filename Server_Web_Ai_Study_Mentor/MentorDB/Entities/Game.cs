namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>games</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 5). Loại đồng bộ <c>game</c> (gói kèm quizzes + questions).
/// </summary>
public class Game : ISyncRow
{
    public long GameId { get; set; }
    public long UserId { get; set; }
    /// <summary>Hội thoại nguồn (chỉ <c>PRACTICE</c>); xóa hội thoại ⇒ NULL, game giữ lại.</summary>
    public long? ConversationId { get; set; }
    /// <summary>STANDARD | EXAM | PRACTICE.</summary>
    public string GameMode { get; set; } = null!;
    public string? Topic { get; set; }
    public DateTime CreatedAt { get; set; }

    public Guid Uid { get; set; }
    public long RowVersion { get; set; }
    public long SyncSeq { get; set; }
    public bool IsDeleted { get; set; }
    public DateTime? DeletedAt { get; set; }
}
