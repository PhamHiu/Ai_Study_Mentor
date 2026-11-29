namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>ai_usage_logs</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 14). Loại đồng bộ <c>ai_usage</c> (chỉ thêm).
/// Server tra (<c>provider</c>, <c>model</c>) trong <see cref="AiModel"/> ⇒ <c>model_id</c> + <c>cost_usd</c>.
/// </summary>
public class AiUsageLog : ISyncRow
{
    public long Id { get; set; }
    public long UserId { get; set; }
    /// <summary>Server gán; không khớp model nào ⇒ NULL.</summary>
    public long? ModelId { get; set; }
    /// <summary>chat | image_extract | enhance | game | practice | insight.</summary>
    public string Feature { get; set; } = null!;
    /// <summary>Chuỗi app gửi (= <c>ai.&lt;vị trí&gt;_provider</c>), không kiểm theo danh sách.</summary>
    public string Provider { get; set; } = null!;
    public string Model { get; set; } = null!;
    [System.ComponentModel.DataAnnotations.MaxLength(16)]
    public string? KeyRef { get; set; }
    public Guid? QuotaGroup { get; set; }
    public int InputTokens { get; set; }
    public int OutputTokens { get; set; }
    /// <summary>Server tính khi nhận push.</summary>
    public decimal CostUsd { get; set; }
    /// <summary>success | error | timeout.</summary>
    public string Status { get; set; } = null!;
    public string? ErrorMessage { get; set; }
    public DateTime CreatedAt { get; set; }

    public Guid Uid { get; set; }
    public long RowVersion { get; set; }
    public long SyncSeq { get; set; }
    public bool IsDeleted { get; set; }
    public DateTime? DeletedAt { get; set; }
}
