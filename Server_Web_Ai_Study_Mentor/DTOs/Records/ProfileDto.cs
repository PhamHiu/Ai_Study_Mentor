namespace Server_Web_Ai_Study_Mentor.DTOs.Records;

/// <summary>
/// <c>data</c> của loại <c>profile</c> (05 Mục 5.3, S0.2) — khớp app <c>dto/record/ProfileDto.kt</c>. <c>uid</c> = <c>users.auth_user_id</c>.
/// Server sở hữu: <c>Email</c>, <c>TotalXp</c> — chỉ trả khi pull, push gửi lên thì bỏ qua.
/// Field bắt buộc đứng trước, field có default / nullable đứng sau (C# bắt buộc) — thứ tự không ảnh hưởng JSON.
/// </summary>
public record ProfileDto(
    string UpdatedAt,
    string? DisplayName = null,
    string? EducationLevel = null,
    string? ExplanationStyle = null,
    List<string>? Subjects = null,
    string? UrlAvt = null,
    int Level = 1,
    int CurrentStreak = 0,
    int LongestStreak = 0,
    string? Email = null,
    long? TotalXp = null)
{
    /// <summary>App không gửi khi rỗng (J1) ⇒ thiếu / null = rỗng, không bao giờ null.</summary>
    public List<string> Subjects { get; init; } = Subjects ?? [];
}
