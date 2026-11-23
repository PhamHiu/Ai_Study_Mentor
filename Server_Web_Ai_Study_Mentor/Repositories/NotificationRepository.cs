using System.Linq.Expressions;
using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.DTOs.Admin;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class NotificationRepository(MentorDbContext db) : INotificationRepository
{
    public void Add(Notification notification) => db.Notifications.Add(notification);

    public Task<Notification?> GetByIdAsync(long notificationId, CancellationToken ct = default) =>
        db.Notifications.FirstOrDefaultAsync(n => n.NotificationId == notificationId, ct);

    public Task<List<NotificationGroupDto>> GetGroupsAsync(int take, CancellationToken ct = default) =>
        QueryGroupsAsync(_ => true, take, ct);

    public async Task<NotificationGroupDto?> GetGroupAsync(long notificationId, CancellationToken ct = default)
    {
        var key = await KeyAsync(notificationId, ct);
        if (key is null) return null;
        var groups = await QueryGroupsAsync(n => n.CreatedByAdmin == key.CreatedByAdmin && n.CreatedAt == key.CreatedAt, 1, ct);
        return groups.FirstOrDefault();
    }

    public async Task<List<NotificationRef>> GetGroupRowsAsync(long notificationId, CancellationToken ct = default)
    {
        var key = await KeyAsync(notificationId, ct);
        if (key is null) return [];
        return await db.Notifications.AsNoTracking()
            .Where(n => !n.IsDeleted && n.CreatedByAdmin == key.CreatedByAdmin && n.CreatedAt == key.CreatedAt)
            .OrderBy(n => n.NotificationId)
            .Select(n => new NotificationRef(n.NotificationId, n.UserId))
            .ToListAsync(ct);
    }

    public Task<List<NotificationRef>> GetDueAsync(DateTime nowUtc, int take, CancellationToken ct = default) =>
        db.Notifications.AsNoTracking()
            .Where(n => !n.IsDeleted && n.Status == NotificationStatus.Scheduled && n.ScheduledAt <= nowUtc)
            .OrderBy(n => n.ScheduledAt).ThenBy(n => n.NotificationId)
            .Take(take)
            .Select(n => new NotificationRef(n.NotificationId, n.UserId))
            .ToListAsync(ct);

    private sealed record GroupKey(long? CreatedByAdmin, DateTime CreatedAt);

    private Task<GroupKey?> KeyAsync(long notificationId, CancellationToken ct) =>
        db.Notifications.AsNoTracking()
            .Where(n => n.NotificationId == notificationId && !n.IsDeleted)
            .Select(n => new GroupKey(n.CreatedByAdmin, n.CreatedAt))
            .FirstOrDefaultAsync(ct);

    /// <summary>
    /// Gom theo lần gửi: cùng <c>created_by_admin</c> + <c>created_at</c> (NotificationService gán chung khi tạo), bỏ dòng đã xóa,
    /// mới trước. Sắp xếp + giới hạn TRƯỚC khi đổi sang DTO để EF dịch được sang SQL.
    /// </summary>
    private Task<List<NotificationGroupDto>> QueryGroupsAsync(Expression<Func<Notification, bool>> filter, int take, CancellationToken ct) =>
        db.Notifications.AsNoTracking()
            .Where(n => !n.IsDeleted).Where(filter)
            .GroupBy(n => new { n.CreatedByAdmin, n.CreatedAt })
            .OrderByDescending(g => g.Key.CreatedAt).ThenByDescending(g => g.Min(n => n.NotificationId))
            .Take(take)
            .Select(g => new NotificationGroupDto(
                g.Min(n => n.NotificationId),
                g.Key.CreatedByAdmin,
                g.Min(n => n.Type)!,
                g.Min(n => n.Title)!,
                g.Min(n => n.Body)!,
                g.Key.CreatedAt,
                g.Min(n => n.ScheduledAt),
                g.Max(n => n.SentAt),
                g.Count(),
                g.Count(n => n.Status == NotificationStatus.Sent),
                g.Count(n => n.IsRead)))
            .ToListAsync(ct);
}
