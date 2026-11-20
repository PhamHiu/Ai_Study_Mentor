namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>messages</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 3). Loại đồng bộ <c>message</c>.
/// Không có <c>user_id</c>: lọc theo user qua <see cref="Conversation"/>.
/// </summary>
public class Message : ISyncRow
{
    public long MessageId { get; set; }
    public long ConversationId { get; set; }
    /// <summary><c>user</c> | <c>ai</c>.</summary>
    public string Sender { get; set; } = null!;
    public string Content { get; set; } = null!;
    /// <summary>Đường dẫn Supabase Storage <c>&lt;authUid&gt;/&lt;uid&gt;.&lt;đuôi&gt;</c>.</summary>
    public string? ImageUrl { get; set; }
    public bool Bookmark { get; set; }
    public Guid? RequestId { get; set; }
    /// <summary>RECEIVED | PROCESSING | COMPLETED | FAILED — app không gửi (S0.3 #1).</summary>
    public string? RequestState { get; set; }
    public DateTime CreatedAt { get; set; }

    public Guid Uid { get; set; }
    public long RowVersion { get; set; }
    public long SyncSeq { get; set; }
    public bool IsDeleted { get; set; }
    public DateTime? DeletedAt { get; set; }
}
