namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>conversation_summary</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 4): 1–1 với <see cref="Conversation"/>,
/// đi kèm gói <c>conversation</c> khi đồng bộ (không có cột đồng bộ riêng).
/// </summary>
public class ConversationSummary
{
    public long ConversationId { get; set; }
    /// <summary>Luôn chứa câu hỏi gốc ⇒ dùng kiểm tra câu hỏi trùng.</summary>
    public string Summary { get; set; } = null!;
    public DateTime UpdatedAt { get; set; }
}
