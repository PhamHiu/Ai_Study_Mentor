namespace Server_Web_Ai_Study_Mentor.DTOs.Records;

/// <summary>
/// <c>data</c> của loại <c>message</c> (05 Mục 5.3) — khớp app <c>dto/record/MessageDto.kt</c>. <c>ConversationUid</c> = <c>uid</c> hội thoại cha.
/// Field bắt buộc đứng trước, field có default / nullable đứng sau (C# bắt buộc) — thứ tự không ảnh hưởng JSON.
/// </summary>
public record MessageDto(
    string ConversationUid,
    string Sender,
    string Content,
    string CreatedAt,
    string? ImageUrl = null,
    bool Bookmark = false,
    string? RequestId = null);
