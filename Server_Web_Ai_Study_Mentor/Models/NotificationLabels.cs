using Microsoft.AspNetCore.Mvc.Rendering;
using Server_Web_Ai_Study_Mentor.DTOs.Admin;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Models;

/// <summary>Nhãn tiếng Việt cho trang Thông báo của Web Admin.</summary>
public static class NotificationLabels
{
    private static readonly Dictionary<string, string> Types = new()
    {
        [NotificationType.System] = "Hệ thống",
        [NotificationType.Reminder] = "Nhắc ôn tập",
        [NotificationType.Quiz] = "Bài kiểm tra",
        [NotificationType.Reward] = "Phần thưởng",
        [NotificationType.Streak] = "Chuỗi ngày học",
    };

    public static string Type(string type) => Types.GetValueOrDefault(type, type);

    /// <summary>Danh sách cho ô chọn loại (thứ tự: hệ thống trước).</summary>
    public static IEnumerable<SelectListItem> TypeOptions => Types.Select(t => new SelectListItem(t.Value, t.Key));

    /// <summary>(nhãn, lớp CSS của tag) theo trạng thái của cả lần gửi.</summary>
    public static (string Text, string Css) Status(NotificationGroupDto g) =>
        g.SentCount == 0 ? ("Đã lên lịch", "info")
        : g.FullySent ? ("Đã gửi", "ok")
        : ("Đang gửi", "warn");

    public static string Source(NotificationGroupDto g) => g.CreatedByAdmin is null ? "Hệ thống" : "Admin";
}
