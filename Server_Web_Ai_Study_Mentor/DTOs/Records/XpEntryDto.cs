namespace Server_Web_Ai_Study_Mentor.DTOs.Records;

/// <summary><c>data</c> của loại <c>xp</c> (05 Mục 5.3) — khớp app <c>dto/record/XpEntryDto.kt</c>. Không sửa sau khi tạo.</summary>
public record XpEntryDto(string SourceType, string SourceRefUid, int XpAmount, string CreatedAt);
