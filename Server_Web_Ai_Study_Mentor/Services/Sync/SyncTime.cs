namespace Server_Web_Ai_Study_Mentor.Services.Sync;

/// <summary>Thời gian trả cho app: ISO 8601 UTC có <c>Z</c> (J6, 11 Mục 2.6). Npgsql đọc <c>timestamptz</c> ra UTC.</summary>
public static class SyncTime
{
    public static string Format(DateTime time) =>
        (time.Kind == DateTimeKind.Unspecified ? DateTime.SpecifyKind(time, DateTimeKind.Utc) : time.ToUniversalTime()).ToString("O");

    public static string? Format(DateTime? time) => time is { } t ? Format(t) : null;
}
