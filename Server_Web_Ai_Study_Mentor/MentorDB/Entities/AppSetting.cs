namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>app_settings</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 16): cấu hình key–value do Admin sửa, trả qua <c>GET /config</c>.
/// Đổi bảng này ⇒ trigger 03 tăng <c>config.version</c>.
/// </summary>
public class AppSetting
{
    /// <summary>vd <c>quota.chat_per_day</c>, <c>ai.primary_model</c>, <c>config.version</c>.</summary>
    public string SettingKey { get; set; } = null!;
    /// <summary>jsonb — số / chuỗi / mảng (app đọc bằng JSON).</summary>
    public string SettingValue { get; set; } = null!;
    public string? Description { get; set; }
    /// <summary>Admin sửa gần nhất.</summary>
    public long? UpdatedBy { get; set; }
    public DateTime UpdatedAt { get; set; }
}
