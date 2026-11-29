using System.Globalization;

namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>
/// Khoảng thời gian tùy chọn "từ ngày – đến ngày" cho các trang quản trị có lọc thời gian.
/// Nhập theo ngày giờ Việt Nam (UTC+7); tự chọn độ chia cột (ngày / tuần / tháng) theo độ dài khoảng.
/// </summary>
public sealed record TimeBuckets(
    DateTime SinceUtc, DateTime UntilUtc, List<DateTime> Keys,
    Func<DateTime, DateTime> KeyOf, Func<DateTime, string> Label, string FromText, string ToText)
{
    private const int MaxSpanDays = 740;

    private static DateTime WeekStart(DateTime d) => d.Date.AddDays(-(((int)d.DayOfWeek + 6) % 7));

    /// <summary>Phân tích from/to (yyyy-MM-dd). Trả null nếu thiếu/không hợp lệ ⇒ dùng mốc dựng sẵn.</summary>
    public static TimeBuckets? Custom(string? from, string? to)
    {
        if (!TryDate(from, out var f) || !TryDate(to, out var t)) return null;
        if (t < f) (f, t) = (t, f);
        if ((t - f).TotalDays > MaxSpanDays) f = t.AddDays(-MaxSpanDays);

        var keys = new List<DateTime>();
        Func<DateTime, DateTime> keyOf; Func<DateTime, string> label;
        var span = (t - f).Days;
        if (span <= 31)
        {
            for (var d = f; d <= t; d = d.AddDays(1)) keys.Add(d);
            keyOf = x => x.Date; label = x => x.ToString("dd/MM");
        }
        else if (span <= 182)
        {
            for (var w = WeekStart(f); w <= t; w = w.AddDays(7)) keys.Add(w);
            keyOf = WeekStart; label = x => x.ToString("dd/MM");
        }
        else
        {
            var m0 = new DateTime(f.Year, f.Month, 1);
            for (var m = m0; m <= t; m = m.AddMonths(1)) keys.Add(m);
            keyOf = x => new DateTime(x.Year, x.Month, 1); label = x => x.ToString("MM/yyyy");
        }

        var sinceUtc = DateTime.SpecifyKind(f.AddHours(-7), DateTimeKind.Utc);
        var untilUtc = DateTime.SpecifyKind(t.AddDays(1).AddHours(-7), DateTimeKind.Utc); // hết ngày "đến"
        return new TimeBuckets(sinceUtc, untilUtc, keys, keyOf, label,
            f.ToString("yyyy-MM-dd"), t.ToString("yyyy-MM-dd"));
    }

    private static bool TryDate(string? s, out DateTime d) =>
        DateTime.TryParseExact((s ?? "").Trim(), "yyyy-MM-dd",
            CultureInfo.InvariantCulture, DateTimeStyles.None, out d);
}
