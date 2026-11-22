using Server_Web_Ai_Study_Mentor.DTOs.Admin;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Repositories;

/// <summary>Bảng <c>notifications</c> phía Admin / job (đọc theo nhóm gửi, tìm dòng đến giờ gửi). Pull của app dùng <c>ISyncRowRepository</c>.</summary>
public interface INotificationRepository
{
    void Add(Notification notification);

    /// <summary>1 dòng (có theo dõi thay đổi).</summary>
    Task<Notification?> GetByIdAsync(long notificationId, CancellationToken ct = default);

    /// <summary>Các lần gửi gần nhất (bỏ dòng đã xóa), mới trước. Chỉ đọc.</summary>
    Task<List<NotificationGroupDto>> GetGroupsAsync(int take, CancellationToken ct = default);

    /// <summary>Nhóm chứa dòng <paramref name="notificationId"/>; không có / đã xóa ⇒ <c>null</c>.</summary>
    Task<NotificationGroupDto?> GetGroupAsync(long notificationId, CancellationToken ct = default);

    /// <summary>Mọi dòng chưa xóa của nhóm chứa <paramref name="notificationId"/>.</summary>
    Task<List<NotificationRef>> GetGroupRowsAsync(long notificationId, CancellationToken ct = default);

    /// <summary>Dòng <c>scheduled</c> chưa xóa có <c>scheduled_at ≤ now</c> (sơ đồ 07 bước 12), cũ trước.</summary>
    Task<List<NotificationRef>> GetDueAsync(DateTime nowUtc, int take, CancellationToken ct = default);
}
