using Server_Web_Ai_Study_Mentor.DTOs.Admin;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Integrations;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Models;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services;

/// <summary>
/// Xem <see cref="INotificationService"/>. Mỗi lệnh ghi cho 1 học sinh chạy trong 1 transaction ngắn
/// <c>ExecuteForUserAsync</c> (luật L7, 11 Mục 2.4) rồi <c>ClearChanges()</c> để không giữ hàng nghìn entity trong bộ nhớ.
/// </summary>
public class NotificationService(
    INotificationRepository notifications,
    IUserRepository users,
    IUnitOfWork unitOfWork,
    IPushSender pushSender,
    TimeProvider time,
    ILogger<NotificationService> logger) : INotificationService
{
    /// <summary>Số lần gửi hiện trên trang danh sách.</summary>
    private const int ListSize = 200;
    /// <summary>Số dòng tối đa xử lý trong 1 lượt gửi (job chạy mỗi phút ⇒ phần còn lại để lượt sau).</summary>
    private const int SendBatch = 2000;

    public async Task<NotificationListViewModel> GetListAsync(string? status, CancellationToken ct = default)
    {
        var all = await notifications.GetGroupsAsync(ListSize, ct);
        var month = VietnamTime.FromUtc(Now());
        var received = all.Sum(g => g.SentCount);
        return new NotificationListViewModel
        {
            Status = status,
            Groups = status switch
            {
                NotificationStatus.Scheduled => all.Where(g => g.SentCount == 0).ToList(),
                NotificationStatus.Sent => all.Where(g => g.SentCount > 0).ToList(),
                _ => all
            },
            ScheduledCount = all.Count(g => g.SentCount == 0),
            SentThisMonth = all.Count(g => g.SentAt is { } s
                && VietnamTime.FromUtc(s).Year == month.Year && VietnamTime.FromUtc(s).Month == month.Month),
            ReceivedCount = received,
            ReadRate = received == 0 ? null : 100.0 * all.Sum(g => g.ReadCount) / received
        };
    }

    public Task<NotificationGroupDto?> GetAsync(long id, CancellationToken ct = default) => notifications.GetGroupAsync(id, ct);

    public async Task<int> CountRecipientsAsync(CancellationToken ct = default) => (await users.GetActiveStudentIdsAsync(ct)).Count;

    public async Task<long> CreateAsync(long adminId, NotificationFormViewModel form, CancellationToken ct = default)
    {
        var (type, title, body, scheduledAt) = Validate(form);
        var recipients = await users.GetActiveStudentIdsAsync(ct);
        if (recipients.Count == 0) throw Invalid("Chưa có học sinh nào đang hoạt động để nhận thông báo.");

        // created_at chung cho cả lần gửi = khóa nhóm (NotificationRepository). Cắt còn mili giây để so khớp sau khi đọc lại từ PostgreSQL.
        var createdAt = Now();
        long? firstId = null;
        foreach (var userId in recipients)
        {
            var row = new Notification
            {
                UserId = userId,
                CreatedByAdmin = adminId,
                Type = type,
                Title = title,
                Body = body,
                Status = NotificationStatus.Scheduled,
                ScheduledAt = scheduledAt ?? createdAt,
                CreatedAt = createdAt,
                Uid = Guid.NewGuid(), // server sinh uid cho thông báo (R3)
                RowVersion = 1
            };
            await unitOfWork.ExecuteForUserAsync(userId, async () =>
            {
                notifications.Add(row);
                await unitOfWork.SaveChangesAsync(ct);
            }, ct);
            unitOfWork.ClearChanges();
            firstId ??= row.NotificationId;
        }

        if (scheduledAt is null) await SendDueAsync(ct);
        return firstId!.Value;
    }

    public async Task UpdateAsync(long id, NotificationFormViewModel form, CancellationToken ct = default)
    {
        await RequireEditableAsync(id, ct);
        var (type, title, body, scheduledAt) = Validate(form);
        var sendAt = scheduledAt ?? Now();

        await ForEachRowAsync(id, n =>
        {
            n.Type = type;
            n.Title = title;
            n.Body = body;
            n.ScheduledAt = sendAt;
            n.RowVersion += 1;
        }, ct);

        if (scheduledAt is null) await SendDueAsync(ct);
    }

    public async Task DeleteAsync(long id, CancellationToken ct = default)
    {
        await RequireEditableAsync(id, ct);
        var now = Now();
        await ForEachRowAsync(id, n =>
        {
            n.IsDeleted = true;
            n.DeletedAt = now;
            n.RowVersion += 1;
        }, ct);
    }

    public async Task<int> SendDueAsync(CancellationToken ct = default)
    {
        var due = await notifications.GetDueAsync(Now(), SendBatch, ct);
        var sent = 0;
        foreach (var item in due)
        {
            ct.ThrowIfCancellationRequested();
            try
            {
                if (await unitOfWork.ExecuteForUserAsync(item.UserId, () => SendOneAsync(item, ct), ct)) sent++;
            }
            catch (Exception e) when (e is not OperationCanceledException)
            {
                // 1 dòng lỗi không chặn các dòng sau; dòng này vẫn scheduled ⇒ lượt sau thử lại
                logger.LogError(e, "Gửi thông báo {NotificationId} lỗi", item.NotificationId);
            }
            finally
            {
                unitOfWork.ClearChanges();
            }
        }
        if (due.Count > 0) logger.LogInformation("Gửi thông báo: {Sent}/{Due} dòng đã gửi", sent, due.Count);
        return sent;
    }

    /// <summary>Chạy trong khóa của user ⇒ job và Admin bấm "gửi ngay" cùng lúc cũng không gửi trùng (kiểm lại trạng thái).</summary>
    private async Task<bool> SendOneAsync(NotificationRef item, CancellationToken ct)
    {
        var n = await notifications.GetByIdAsync(item.NotificationId, ct);
        if (n is null || n.IsDeleted || n.Status != NotificationStatus.Scheduled) return false;

        var user = await users.GetByIdAsync(item.UserId, ct);
        if (user?.FcmToken is { Length: > 0 } token)
        {
            switch (await pushSender.SendAsync(token, n.Title, n.Body, n.Type, ct))
            {
                case PushResult.RetryLater:
                    return false;
                case PushResult.InvalidToken:
                    user.FcmToken = null; // sơ đồ 07 bước 18
                    break;
            }
        }
        // Không có token (chưa mở app / token hỏng): vẫn đánh dấu đã gửi ⇒ lần đồng bộ sau thông báo về hộp thư (F60)
        n.Status = NotificationStatus.Sent;
        n.SentAt = Now();
        await unitOfWork.SaveChangesAsync(ct);
        return true;
    }

    private async Task RequireEditableAsync(long id, CancellationToken ct)
    {
        var group = await notifications.GetGroupAsync(id, ct)
                    ?? throw new AppException(StatusCodes.Status404NotFound, ErrorCodes.Validation, "Không tìm thấy thông báo.");
        if (!group.Editable) throw Invalid("Chỉ sửa hoặc xóa được thông báo đang ở trạng thái đã lên lịch.");
    }

    /// <summary>Sửa từng dòng còn <c>scheduled</c> của nhóm, mỗi dòng trong khóa của người nhận.</summary>
    private async Task ForEachRowAsync(long id, Action<Notification> change, CancellationToken ct)
    {
        foreach (var item in await notifications.GetGroupRowsAsync(id, ct))
        {
            await unitOfWork.ExecuteForUserAsync(item.UserId, async () =>
            {
                var n = await notifications.GetByIdAsync(item.NotificationId, ct);
                if (n is null || n.IsDeleted || n.Status != NotificationStatus.Scheduled) return; // job vừa gửi xong
                change(n);
                await unitOfWork.SaveChangesAsync(ct);
            }, ct);
            unitOfWork.ClearChanges();
        }
    }

    /// <summary>Sơ đồ 07 bước 3: loại hợp lệ, tiêu đề / nội dung không rỗng, giờ hẹn ở tương lai. Trả giờ hẹn UTC (null = gửi ngay).</summary>
    private (string Type, string Title, string Body, DateTime? ScheduledAtUtc) Validate(NotificationFormViewModel form)
    {
        var type = form.Type?.Trim().ToLowerInvariant() ?? "";
        if (!NotificationType.All.Contains(type)) throw Invalid("Loại thông báo không hợp lệ.");
        var title = form.Title?.Trim() ?? "";
        var body = form.Body?.Trim() ?? "";
        if (title.Length == 0 || body.Length == 0) throw Invalid("Tiêu đề và nội dung không được để trống.");
        if (title.Length > 150) throw Invalid("Tiêu đề tối đa 150 ký tự.");
        if (body.Length > 1000) throw Invalid("Nội dung tối đa 1000 ký tự.");

        if (form.SendNow) return (type, title, body, null);
        if (form.ScheduledAt is not { } local) throw Invalid("Vui lòng chọn thời điểm gửi.");
        var utc = VietnamTime.ToUtc(local);
        if (utc <= Now()) throw Invalid("Thời điểm gửi phải ở tương lai.");
        return (type, title, body, utc);
    }

    private static AppException Invalid(string message) =>
        new(StatusCodes.Status400BadRequest, ErrorCodes.Validation, message);

    /// <summary>Giờ UTC hiện tại, cắt còn mili giây (PostgreSQL lưu đến micro giây ⇒ đọc lại vẫn bằng nhau).</summary>
    private DateTime Now()
    {
        var ticks = time.GetUtcNow().UtcTicks;
        return new DateTime(ticks - ticks % TimeSpan.TicksPerMillisecond, DateTimeKind.Utc);
    }
}
