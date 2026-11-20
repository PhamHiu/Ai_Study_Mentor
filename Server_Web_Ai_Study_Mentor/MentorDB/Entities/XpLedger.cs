namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>xp_ledger</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 10). Loại đồng bộ <c>xp</c> (chỉ thêm).
/// <c>users.total_xp</c> = SUM(<c>xp_amount</c>) — server tính khi nhận push.
/// </summary>
public class XpLedger : ISyncRow
{
    public long Id { get; set; }
    public long UserId { get; set; }
    /// <summary>chat | practice | quiz | review | retake.</summary>
    public string SourceType { get; set; } = null!;
    /// <summary>UUID bản ghi nguồn (tin nhắn / bài làm / quiz / hội thoại) — không có FK.</summary>
    public Guid SourceRefUid { get; set; }
    public int XpAmount { get; set; }
    public DateTime CreatedAt { get; set; }

    public Guid Uid { get; set; }
    public long RowVersion { get; set; }
    public long SyncSeq { get; set; }
    public bool IsDeleted { get; set; }
    public DateTime? DeletedAt { get; set; }
}
