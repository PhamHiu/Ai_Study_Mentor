namespace Server_Web_Ai_Study_Mentor.DTOs.Admin;

/// <summary>
/// 1 lần Admin / hệ thống gửi thông báo = nhiều dòng <c>notifications</c> (1 dòng / 1 người nhận — sơ đồ 07) cùng
/// <c>created_by_admin</c> + <c>created_at</c>. <see cref="Id"/> = <c>notification_id</c> nhỏ nhất của nhóm, dùng trên URL.
/// </summary>
public record NotificationGroupDto(
    long Id,
    long? CreatedByAdmin,
    string Type,
    string Title,
    string Body,
    DateTime CreatedAt,
    DateTime? ScheduledAt,
    DateTime? SentAt,
    int RecipientCount,
    int SentCount,
    int ReadCount)
{
    /// <summary>ADM04.04: chỉ sửa / xóa khi chưa gửi cho ai (mọi dòng còn <c>scheduled</c>).</summary>
    public bool Editable => SentCount == 0;

    /// <summary>Đã gửi hết (mọi dòng <c>sent</c>).</summary>
    public bool FullySent => SentCount == RecipientCount;
}

/// <summary>Khóa của 1 dòng thông báo cần xử lý: gửi / sửa / xóa từng người trong <c>ExecuteForUserAsync</c>.</summary>
public record NotificationRef(long NotificationId, long UserId);
