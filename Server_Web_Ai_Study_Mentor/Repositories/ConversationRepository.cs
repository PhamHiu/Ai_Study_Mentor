using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class ConversationRepository(MentorDbContext db) : IConversationRepository
{
    public Task<long> GetOwnerIdAsync(long conversationId, CancellationToken ct = default) =>
        db.Conversations.Where(c => c.ConversationId == conversationId).Select(c => c.UserId).FirstAsync(ct);

    public Task<ConversationSummary?> GetSummaryAsync(long conversationId, CancellationToken ct = default) =>
        db.ConversationSummaries.FirstOrDefaultAsync(s => s.ConversationId == conversationId, ct);

    public void AddSummary(ConversationSummary summary) => db.ConversationSummaries.Add(summary);

    public Task SoftDeleteMessagesAsync(long conversationId, CancellationToken ct = default) =>
        db.Messages.Where(m => m.ConversationId == conversationId && !m.IsDeleted)
            .ExecuteUpdateAsync(s => s
                .SetProperty(m => m.IsDeleted, true)
                .SetProperty(m => m.DeletedAt, DateTime.UtcNow), ct);

    public Task<bool> RequestIdExistsAsync(long conversationId, Guid requestId, CancellationToken ct = default) =>
        db.Messages.AnyAsync(m => m.ConversationId == conversationId && m.RequestId == requestId, ct);
}
