namespace Server_Web_Ai_Study_Mentor.DTOs.Records;

/// <summary>
/// <c>data</c> của loại <c>feedback</c> (05 Mục 5.3) — khớp app <c>dto/record/FeedbackDto.kt</c>. Server sở hữu: <c>Status</c>, <c>AdminNote</c>.
/// Field bắt buộc đứng trước, field có default / nullable đứng sau (C# bắt buộc) — thứ tự không ảnh hưởng JSON.
/// </summary>
public record FeedbackDto(
    string Category,
    string Content,
    string CreatedAt,
    string Status = "new",
    string? AdminNote = null);
