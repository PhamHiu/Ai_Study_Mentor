namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>
/// Admin nhập / xem giờ theo giờ Việt Nam (UTC+7, không đổi giờ mùa hè — như <c>GamificationService.VietnamOffset</c>);
/// database lưu UTC.
/// </summary>
public static class VietnamTime
{
    public static readonly TimeSpan Offset = TimeSpan.FromHours(7);

    /// <summary>Giờ VN (ô <c>datetime-local</c>, Kind không xác định) ⇒ UTC.</summary>
    public static DateTime ToUtc(DateTime vietnamLocal) =>
        DateTime.SpecifyKind(DateTime.SpecifyKind(vietnamLocal, DateTimeKind.Unspecified) - Offset, DateTimeKind.Utc);

    /// <summary>UTC ⇒ giờ VN để hiển thị.</summary>
    public static DateTime FromUtc(DateTime utc) =>
        DateTime.SpecifyKind((utc.Kind == DateTimeKind.Unspecified ? utc : utc.ToUniversalTime()) + Offset, DateTimeKind.Unspecified);

    public static string Format(DateTime? utc, string format = "dd/MM/yyyy · HH:mm") =>
        utc is { } t ? FromUtc(t).ToString(format) : "—";
}
