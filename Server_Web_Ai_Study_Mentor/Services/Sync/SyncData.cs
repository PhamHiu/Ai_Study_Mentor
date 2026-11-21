using System.Globalization;
using System.Text.Json;
using Server_Web_Ai_Study_Mentor.Helpers;

namespace Server_Web_Ai_Study_Mentor.Services.Sync;

/// <summary>
/// Đọc + kiểm phần <c>data</c> của 1 mục push (D7c, 11 Mục 3.8). Sai ⇒ ném <c>AppException(VALIDATION_ERROR)</c>
/// ⇒ <c>SyncService</c> trả <c>REJECTED</c>. Chỉ chặn giá trị vô lý, không tính lại.
/// </summary>
public static class SyncData
{
    /// <summary>
    /// Như JSON của MVC (camelCase) + thiếu tham số bắt buộc / null ở field không null ⇒ lỗi (J4 — app luôn gửi field bắt buộc).
    /// </summary>
    private static readonly JsonSerializerOptions Options = new(JsonSerializerDefaults.Web)
    {
        RespectRequiredConstructorParameters = true,
        RespectNullableAnnotations = true,
    };

    public static AppException Invalid(string message) =>
        new(StatusCodes.Status400BadRequest, AppConstants.ErrorCodes.Validation, message);

    public static T Parse<T>(JsonElement data)
    {
        try
        {
            return data.Deserialize<T>(Options) ?? throw Invalid("Thiếu data");
        }
        catch (JsonException ex)
        {
            throw Invalid($"data không hợp lệ: {ex.Message}");
        }
    }

    /// <summary>Thời gian ISO 8601 (J6) ⇒ UTC; không sau <c>now + ClockSkewMinutes</c>.</summary>
    public static DateTime Time(string value, string field)
    {
        if (!DateTime.TryParse(value, CultureInfo.InvariantCulture,
                DateTimeStyles.AdjustToUniversal | DateTimeStyles.AssumeUniversal, out var time))
            throw Invalid($"{field} không phải thời gian ISO 8601");
        if (time > DateTime.UtcNow.AddMinutes(AppConstants.Sync.ClockSkewMinutes))
            throw Invalid($"{field} ở tương lai");
        return DateTime.SpecifyKind(time, DateTimeKind.Utc);
    }

    public static string Text(string value, string field, int maxLength, bool allowEmpty = false)
    {
        if (!allowEmpty && string.IsNullOrWhiteSpace(value)) throw Invalid($"{field} rỗng");
        if (value.Length > maxLength) throw Invalid($"{field} dài quá {maxLength} ký tự");
        return value;
    }

    public static string OneOf(string value, string field, string[] allowed) =>
        allowed.Contains(value) ? value : throw Invalid($"{field} không hợp lệ: {value}");

    /// <summary><paramref name="min"/> ≤ giá trị ≤ <paramref name="max"/> (vd <c>score ≤ totalPoints</c>, hoặc giới hạn cột <c>numeric</c>).</summary>
    public static T Range<T>(T value, string field, T min, T max) where T : IComparable<T> =>
        value.CompareTo(min) >= 0 && value.CompareTo(max) <= 0 ? value : throw Invalid($"{field} phải trong [{min}, {max}]: {value}");

    public static Guid Uid(string value, string field) =>
        Guid.TryParse(value, out var uid) ? uid : throw Invalid($"{field} phải là GUID");
}
