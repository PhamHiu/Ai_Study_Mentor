using Server_Web_Ai_Study_Mentor.DTOs.Admin;

namespace Server_Web_Ai_Study_Mentor.Models;

/// <summary>Trang danh sách thông báo (ADM04.01, ADM04.05).</summary>
public class NotificationListViewModel
{
    public List<NotificationGroupDto> Groups { get; init; } = [];

    /// <summary>Bộ lọc đang chọn: <c>null</c> (tất cả) · <c>scheduled</c> · <c>sent</c>.</summary>
    public string? Status { get; init; }

    /// <summary>Số lần gửi còn chờ (chưa gửi cho ai).</summary>
    public int ScheduledCount { get; init; }

    /// <summary>Số lần gửi đã gửi trong tháng này (giờ VN).</summary>
    public int SentThisMonth { get; init; }

    /// <summary>Tổng lượt người đã nhận (dòng <c>sent</c>).</summary>
    public int ReceivedCount { get; init; }

    /// <summary>Tỷ lệ đã đọc trên số đã nhận, 0–100; chưa ai nhận ⇒ <c>null</c>.</summary>
    public double? ReadRate { get; init; }
}
