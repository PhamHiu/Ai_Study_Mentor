namespace Server_Web_Ai_Study_Mentor.DTOs.Records;

/// <summary>
/// <c>data</c> của loại <c>conversation</c> (05 Mục 5.3) — khớp app <c>dto/record/ConversationDto.kt</c>. Thời gian ISO 8601 UTC.
/// Field bắt buộc đứng trước, field có default / nullable đứng sau (C# bắt buộc) — thứ tự không ảnh hưởng JSON.
/// </summary>
public record ConversationDto(
    string CreatedAt,
    string UpdatedAt,
    string? Title = null,
    string? Subject = null,
    bool IsFavorite = false,
    string? Summary = null);
