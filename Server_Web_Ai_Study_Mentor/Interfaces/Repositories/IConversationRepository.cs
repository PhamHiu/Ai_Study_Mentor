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

    /// <summary>Pull: summary của nhiều hội thoại (1 truy vấn / trang) ⇒ <c>conversation_id</c> ⇒ summary.</summary>
    Task<Dictionary<long, string>> GetSummariesAsync(IReadOnlyCollection<long> conversationIds, CancellationToken ct = default);

    /// <summary>
    /// Pull <c>message</c>: tối đa <paramref name="take"/> tin nhắn thuộc hội thoại của user (JOIN — <c>messages</c> không có
    /// <c>user_id</c>, L6), <c>sync_seq &gt; after</c>, tăng dần, gồm cả đã xóa; kèm <c>uid</c> hội thoại. Chỉ đọc.
    /// </summary>
    Task<List<MessageRow>> GetMessagePageAsync(long userId, long after, int take, CancellationToken ct = default);
}

/// <summary>1 tin nhắn + <c>uid</c> hội thoại cha (cho <c>MessageDto.ConversationUid</c>).</summary>
public record MessageRow(Message Message, Guid ConversationUid);
