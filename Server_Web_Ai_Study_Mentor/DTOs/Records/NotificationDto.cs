namespace Server_Web_Ai_Study_Mentor.DTOs.Records;

/// <summary>
/// <c>data</c> của loại <c>notification</c> (05 Mục 5.3, S0.2) — khớp app <c>dto/record/NotificationDto.kt</c>.
/// Server tạo; app chỉ gửi lên <c>IsRead</c> (mọi field khác server sở hữu).
/// Field bắt buộc đứng trước, field có default / nullable đứng sau (C# bắt buộc) — thứ tự không ảnh hưởng JSON.
/// </summary>
public record NotificationDto(
    string Type,
    string Title,
    string Body,
    string CreatedAt,
    bool IsRead = false,
    string? SentAt = null);
