using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services.Sync.Handlers;

/// <summary>
/// <c>conversation</c> + bảng con <c>conversation_summary</c> (đi kèm cha, không đồng bộ riêng — D4).
/// Xóa hội thoại (kể cả nháp) ⇒ xóa mềm mọi tin nhắn; <c>games</c> giữ nguyên (kế hoạch S4.4 #2, 11 Mục 3.7).
/// </summary>
public class ConversationSyncHandler(
    ISyncRowRepository<Conversation> conversations,
    IConversationRepository chat,
    IUnitOfWork unitOfWork) : ISyncHandler
{
    public const int TitleMaxLength = 200;
    public const int SubjectMaxLength = 50;

    public string Entity => SyncEntity.Conversation;

    public async Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct = default)
    {
        var uid = Guid.Parse(change.Uid);
        var row = await conversations.GetByUidAsync(uid, ct);
        if (row != null && row.UserId != userId) throw SyncRules.Forbidden();

        if (change.Deleted)
        {
            if (row == null || row.IsDeleted) return SyncRules.Result(change, PushStatus.Ignored);
            conversations.SoftDelete(row, change.RowVersion);
            await chat.SoftDeleteMessagesAsync(row.ConversationId, ct);
            await unitOfWork.SaveChangesAsync(ct);
            return SyncRules.Result(change, PushStatus.Applied);
        }

        var dto = SyncData.Parse<ConversationDto>(change.Data);
        var title = dto.Title is null ? null : SyncData.Text(dto.Title, "title", TitleMaxLength, allowEmpty: true);
        var subject = dto.Subject is null ? null : SyncData.Text(dto.Subject, "subject", SubjectMaxLength, allowEmpty: true);
        var createdAt = SyncData.Time(dto.CreatedAt, "createdAt");
        var updatedAt = SyncData.Time(dto.UpdatedAt, "updatedAt");

        if (row == null)
        {
            row = new Conversation { Uid = uid, UserId = userId, CreatedAt = createdAt };
            conversations.Add(row);
        }
        else if (row.IsDeleted || change.RowVersion <= row.RowVersion)
        {
            await conversations.TouchAsync(uid, ct); // D1 / D5: bản server thắng ⇒ máy gửi pull lại
            return SyncRules.Result(change, PushStatus.Ignored);
        }

        row.Title = title;
        row.Subject = subject;
        row.IsFavorite = dto.IsFavorite;
        row.UpdatedAt = updatedAt;
        row.RowVersion = change.RowVersion;
        await unitOfWork.SaveChangesAsync(ct); // có ConversationId cho summary

        // Summary null ⇒ giữ nguyên (app chưa tóm tắt), không xóa bản đã có
        if (dto.Summary is not null)
        {
            var summary = await chat.GetSummaryAsync(row.ConversationId, ct);
            if (summary == null) chat.AddSummary(summary = new ConversationSummary { ConversationId = row.ConversationId });
            summary.Summary = dto.Summary;
            summary.UpdatedAt = DateTime.UtcNow;
            await unitOfWork.SaveChangesAsync(ct);
        }
        return SyncRules.Result(change, PushStatus.Applied);
    }

    /// <summary>Làm ở S5 (M2–M5).</summary>
    public Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct = default) =>
        throw new NotImplementedException("S5: pull chưa làm cho loại này");
}
