namespace Server_Web_Ai_Study_Mentor.DTOs.Records;

/// <summary>
/// <c>data</c> của loại <c>ai_usage</c> (05 Mục 5.3) — khớp app <c>dto/record/AiUsageLogDto.kt</c>.
/// <c>Provider</c> / <c>Model</c> = chuỗi <c>ai.&lt;vị trí&gt;_provider</c> / <c>_model</c>. Server sở hữu: <c>cost_usd</c>, <c>model_id</c> (không có trong DTO).
/// Field bắt buộc đứng trước, field có default / nullable đứng sau (C# bắt buộc) — thứ tự không ảnh hưởng JSON.
/// </summary>
public record AiUsageLogDto(
    string Feature,
    string Provider,
    string Model,
    string Status,
    string CreatedAt,
    int InputTokens = 0,
    int OutputTokens = 0,
    string? ErrorMessage = null,
    string? KeyRef = null,
    Guid? QuotaGroup = null);
