namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>Bảng <c>conversations</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 2). Loại đồng bộ <c>conversation</c>.</summary>
public class Conversation : ISyncRow
{
    public long ConversationId { get; set; }
    public long UserId { get; set; }
    public string? Title { get; set; }
    /// <summary>Môn AI nhận diện ở câu trả lời đầu.</summary>
    public string? Subject { get; set; }
    public bool IsFavorite { get; set; }
    public DateTime CreatedAt { get; set; }
    public DateTime UpdatedAt { get; set; }

    public Guid Uid { get; set; }
    public long RowVersion { get; set; }
    public long SyncSeq { get; set; }
    public bool IsDeleted { get; set; }
    public DateTime? DeletedAt { get; set; }
}
