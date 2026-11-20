namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>notifications</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 13). Loại đồng bộ <c>notification</c>:
/// server tạo (sinh <c>uid</c>), app chỉ gửi lên <c>is_read</c>.
/// </summary>
public class Notification : ISyncRow
{
    public long NotificationId { get; set; }
    /// <summary>Người nhận.</summary>
    public long UserId { get; set; }
    /// <summary>NULL ⇒ hệ thống tự gửi (nhắc ôn, tổng kết).</summary>
    public long? CreatedByAdmin { get; set; }
    /// <summary>reminder | quiz | reward | streak | system.</summary>
    public string Type { get; set; } = null!;
    public string Title { get; set; } = null!;
    public string Body { get; set; } = null!;
    public bool IsRead { get; set; }
    /// <summary>sent | scheduled — pull chỉ trả <c>sent</c>.</summary>
    public string Status { get; set; } = null!;
    public DateTime? ScheduledAt { get; set; }
    public DateTime? SentAt { get; set; }
    public DateTime CreatedAt { get; set; }

    public Guid Uid { get; set; }
    public long RowVersion { get; set; }
    public long SyncSeq { get; set; }
    public bool IsDeleted { get; set; }
    public DateTime? DeletedAt { get; set; }
}
