using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Repositories;

/// <summary>Truy vấn riêng của hội thoại / tin nhắn khi nhận push (thao tác chung ở <see cref="ISyncRowRepository{T}"/>).</summary>
public interface IConversationRepository
{
    /// <summary><c>user_id</c> chủ hội thoại.</summary>
    Task<long> GetOwnerIdAsync(long conversationId, CancellationToken ct = default);

    /// <summary><c>conversation_summary</c> của hội thoại (có theo dõi thay đổi), chưa có ⇒ null.</summary>
    Task<ConversationSummary?> GetSummaryAsync(long conversationId, CancellationToken ct = default);

    void AddSummary(ConversationSummary summary);

    /// <summary>Xóa mềm mọi tin nhắn chưa xóa của hội thoại (D5) — chạy ngay; trigger cấp <c>sync_seq</c> mới cho từng tin.</summary>
    Task SoftDeleteMessagesAsync(long conversationId, CancellationToken ct = default);

    /// <summary>Đã có tin nhắn cùng <c>request_id</c> trong hội thoại (UNIQUE <c>conversation_id, request_id</c>).</summary>
    Task<bool> RequestIdExistsAsync(long conversationId, Guid requestId, CancellationToken ct = default);
}
