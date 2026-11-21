using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services.Sync.Handlers;

/// <summary>
/// <c>notification</c> — Admin / hệ thống tạo; app chỉ gửi lên trạng thái đã đọc. D3 (11 Mục 3.2): <c>is_read = stored OR sent</c>,
/// <c>row_version = max</c> ⇒ APPLIED; mọi field khác do server sở hữu. App không tạo / xóa thông báo (kế hoạch S4.4 #9).
/// </summary>
public class NotificationSyncHandler(ISyncRowRepository<Notification> notifications, IUnitOfWork unitOfWork) : ISyncHandler
{
    public string Entity => SyncEntity.Notification;

    public async Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct = default)
    {
        var uid = Guid.Parse(change.Uid);
        var row = await notifications.GetByUidAsync(uid, ct);
        if (row == null) return SyncRules.Result(change, PushStatus.Ignored);
        if (row.UserId != userId) throw SyncRules.Forbidden();
        if (change.Deleted) throw SyncData.Invalid("Không xóa thông báo qua đồng bộ");

        var dto = SyncData.Parse<NotificationDto>(change.Data);
        if (!row.IsDeleted)
        {
            row.IsRead = row.IsRead || dto.IsRead;
            row.RowVersion = Math.Max(row.RowVersion, change.RowVersion);
            await unitOfWork.SaveChangesAsync(ct);
        }
        // Có thể không đổi gì (đã đọc / đã xóa) ⇒ vẫn chạm để máy gửi pull lại bản server (D1, D5)
        await notifications.TouchAsync(uid, ct);
        return SyncRules.Result(change, row.IsDeleted ? PushStatus.Ignored : PushStatus.Applied);
    }

    /// <summary>= cột <c>notifications.status</c> khi đã gửi (Admin / job đặt).</summary>
    public const string SentStatus = "sent";

    /// <summary>Chỉ thông báo đã gửi — lọc SAU khi quét (P1); hẹn giờ ⇒ lúc gửi có seq mới ⇒ lượt sau pull được.</summary>
    public async Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct = default) =>
        SyncPage<Notification>.From(await notifications.GetPageAsync(n => n.UserId == userId, after, limit + 1, ct), limit)
            .ToResponse(after, n => n.SyncSeq, rows => rows.Where(n => n.Status == SentStatus).Select(n => SyncRules.Item(n, () =>
                new NotificationDto(n.Type, n.Title, n.Body, SyncTime.Format(n.CreatedAt), n.IsRead, SyncTime.Format(n.SentAt)))));
}
