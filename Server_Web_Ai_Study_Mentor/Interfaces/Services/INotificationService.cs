using Server_Web_Ai_Study_Mentor.DTOs.Admin;
using Server_Web_Ai_Study_Mentor.Models;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Services;

/// <summary>
/// Thông báo (05 Mục 7, sơ đồ 07): Admin tạo / sửa / xóa; tạo 1 dòng <c>notifications</c> cho từng học sinh qua
/// <c>ExecuteForUserAsync</c>; gửi push qua <c>IPushSender</c> khi đến giờ. Lỗi nhập liệu ⇒ <c>AppException</c> 400.
/// </summary>
public interface INotificationService
{
    /// <summary>ADM04.01, ADM04.05: các lần gửi gần nhất + thống kê. <paramref name="status"/>: <c>scheduled</c> | <c>sent</c> | null.</summary>
    Task<NotificationListViewModel> GetListAsync(string? status, CancellationToken ct = default);

    /// <summary>1 lần gửi; không có ⇒ <c>null</c>.</summary>
    Task<NotificationGroupDto?> GetAsync(long id, CancellationToken ct = default);

    /// <summary>Số học sinh đang hoạt động (người sẽ nhận).</summary>
    Task<int> CountRecipientsAsync(CancellationToken ct = default);

    /// <summary>ADM04.02, ADM04.03: tạo cho mọi học sinh đang hoạt động; gửi ngay thì gửi luôn. Trả id của lần gửi.</summary>
    Task<long> CreateAsync(long adminId, NotificationFormViewModel form, CancellationToken ct = default);

    /// <summary>ADM04.04: chỉ sửa được khi chưa gửi cho ai.</summary>
    Task UpdateAsync(long id, NotificationFormViewModel form, CancellationToken ct = default);

    /// <summary>ADM04.04: chỉ xóa được khi chưa gửi cho ai — xóa mềm (11 Mục 3.7).</summary>
    Task DeleteAsync(long id, CancellationToken ct = default);

    /// <summary>
    /// Gửi các dòng <c>scheduled</c> đã đến giờ (sơ đồ 07 bước 12–20): có token ⇒ push; token hỏng ⇒ xóa token;
    /// lỗi tạm ⇒ giữ <c>scheduled</c> để lượt sau gửi lại. Trả số dòng đã chuyển sang <c>sent</c>.
    /// </summary>
    Task<int> SendDueAsync(CancellationToken ct = default);
}
