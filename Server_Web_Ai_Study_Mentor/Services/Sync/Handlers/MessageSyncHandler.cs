using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services.Sync.Handlers;

/// <summary>
/// <c>message</c> — cha là hội thoại (<c>conversationUid</c>), không có <c>user_id</c> riêng: chủ = chủ hội thoại.
/// Sửa được: content, image_url, bookmark (kế hoạch S4.4 #3). <c>imageUrl</c> phải nằm trong thư mục Storage của user (D7b).
/// </summary>
public class MessageSyncHandler(
    ISyncRowRepository<Message> messages,
    ISyncRowRepository<Conversation> conversations,
    IConversationRepository chat,
    IUserRepository users,
    IUnitOfWork unitOfWork) : ISyncHandler
{
    /// <summary>= <c>ChatRepositoryImpl.SENDER_USER</c>, <c>SENDER_AI</c> của app.</summary>
    public static readonly string[] Senders = ["user", "ai"];
    public const int ImageUrlMaxLength = 500;

    public string Entity => SyncEntity.Message;

    public async Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct = default)
    {
        var uid = Guid.Parse(change.Uid);
        var row = await messages.GetByUidAsync(uid, ct);
        if (row != null && await chat.GetOwnerIdAsync(row.ConversationId, ct) != userId) throw SyncRules.Forbidden();

        if (change.Deleted)
        {
            if (row == null || row.IsDeleted) return SyncRules.Result(change, PushStatus.Ignored);
            messages.SoftDelete(row, change.RowVersion);
            await unitOfWork.SaveChangesAsync(ct);
            return SyncRules.Result(change, PushStatus.Applied);
        }

        var dto = SyncData.Parse<MessageDto>(change.Data);
        if (!Guid.TryParse(dto.ConversationUid, out var conversationUid)) throw SyncData.Invalid("conversationUid phải là GUID");
        var sender = SyncData.OneOf(dto.Sender, "sender", Senders);
        var content = SyncData.Text(dto.Content, "content", int.MaxValue);
        var createdAt = SyncData.Time(dto.CreatedAt, "createdAt");
        var imageUrl = dto.ImageUrl is null ? null : await CheckImageUrlAsync(userId, dto.ImageUrl, ct);
        Guid? requestId = null;
        if (dto.RequestId is not null)
            requestId = Guid.TryParse(dto.RequestId, out var r) ? r : throw SyncData.Invalid("requestId phải là GUID");

        if (row != null)
        {
            if (row.IsDeleted || change.RowVersion <= row.RowVersion)
            {
                await messages.TouchAsync(uid, ct); // D1 / D5
                return SyncRules.Result(change, PushStatus.Ignored);
            }
            row.Content = content;
            row.ImageUrl = imageUrl;
            row.Bookmark = dto.Bookmark;
            row.RowVersion = change.RowVersion;
            await unitOfWork.SaveChangesAsync(ct);
            return SyncRules.Result(change, PushStatus.Applied);
        }

        var parent = await conversations.GetByUidAsync(conversationUid, ct) ?? throw SyncRules.ParentMissing();
        if (parent.UserId != userId) throw SyncRules.Forbidden();
        if (parent.IsDeleted) return SyncRules.Result(change, PushStatus.Ignored); // xóa thắng sửa — không tạo con
        if (requestId is { } rid && await chat.RequestIdExistsAsync(parent.ConversationId, rid, ct))
            throw SyncData.Invalid("requestId đã có trong hội thoại");

        messages.Add(new Message
        {
            Uid = uid,
            ConversationId = parent.ConversationId,
            RowVersion = change.RowVersion,
            Sender = sender,
            Content = content,
            ImageUrl = imageUrl,
            Bookmark = dto.Bookmark,
            RequestId = requestId,
            CreatedAt = createdAt,
        });
        await unitOfWork.SaveChangesAsync(ct);
        return SyncRules.Result(change, PushStatus.Applied);
    }

    /// <summary>D7b: ảnh nằm ở <c>&lt;authUid&gt;/…</c> của chính user trong Storage.</summary>
    private async Task<string> CheckImageUrlAsync(long userId, string imageUrl, CancellationToken ct)
    {
        SyncData.Text(imageUrl, "imageUrl", ImageUrlMaxLength);
        var user = await users.GetByIdAsync(userId, ct) ?? throw SyncRules.Forbidden();
        return imageUrl.StartsWith($"{user.AuthUserId}/", StringComparison.OrdinalIgnoreCase)
            ? imageUrl
            : throw SyncData.Invalid("imageUrl không thuộc thư mục của bạn");
    }

    /// <summary>Lọc qua hội thoại của user (JOIN), kèm <c>conversationUid</c>.</summary>
    public async Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct = default) =>
        SyncPage<MessageRow>.From(await chat.GetMessagePageAsync(userId, after, limit + 1, ct), limit)
            .ToResponse(after, r => r.Message.SyncSeq, rows => rows.Select(r => SyncRules.Item(r.Message, () =>
                new MessageDto(r.ConversationUid.ToString(), r.Message.Sender, r.Message.Content, SyncTime.Format(r.Message.CreatedAt),
                    r.Message.ImageUrl, r.Message.Bookmark, r.Message.RequestId?.ToString()))));
}
