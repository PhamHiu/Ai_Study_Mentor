namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>users</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 1; kiểu cột theo ERD).
/// Dòng được tạo bằng trigger <c>Scripts/01_auth_user_trigger.sql</c> khi có tài khoản Supabase Auth mới.
/// <c>role</c>, <c>status</c>, <c>email</c>, <c>total_xp</c> do server sở hữu — app không ghi được.
/// </summary>
public class User
{
    public long UserId { get; set; }
    public string? Email { get; set; }
    /// <summary><c>sub</c> trong JWT Supabase = <c>auth.users.id</c>; cũng là <c>uid</c> khi đồng bộ <c>profile</c>.</summary>
    public Guid AuthUserId { get; set; }
    public string? DisplayName { get; set; }
    /// <summary><c>student</c> | <c>admin</c> (<see cref="Helpers.AppConstants.Roles"/>).</summary>
    public string Role { get; set; } = Helpers.AppConstants.Roles.Student;
    public string? EducationLevel { get; set; }
    public DateOnly? BirthDate { get; set; }
    public string? UrlAvt { get; set; }
    public bool IsMinor { get; set; }
    public string? ConsentStatus { get; set; }
    public string? ExplanationStyle { get; set; }
    /// <summary>jsonb — mảng tên môn.</summary>
    public string? Subjects { get; set; }
    public long TotalXp { get; set; }
    public int Level { get; set; }
    public int CurrentStreak { get; set; }
    public int LongestStreak { get; set; }
    public string? FcmToken { get; set; }
    /// <summary><c>active</c> | <c>locked</c> (<see cref="Helpers.AppConstants.UserStatus"/>).</summary>
    public string Status { get; set; } = Helpers.AppConstants.UserStatus.Active;
    public DateTime CreatedAt { get; set; }
    public DateTime UpdatedAt { get; set; }
    public long RowVersion { get; set; }
    /// <summary>Gán bằng trigger <c>Scripts/03_sync_seq.sql</c> — code C# không tự gán.</summary>
    public long SyncSeq { get; set; }
}
