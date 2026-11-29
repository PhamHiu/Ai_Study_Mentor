using System.Collections.Concurrent;

namespace Server_Web_Ai_Study_Mentor.Services.Ai;

/// <summary>
/// Khóa tạm 1 model (theo <c>provider:model</c>) sau lỗi hạn mức — các lượt sau đi thẳng sang vị trí khác, không mất
/// thêm 1 lần gọi thất bại. Singleton, chỉ trong bộ nhớ (khởi động lại server ⇒ hết khóa). Chuyển từ app <c>AiProviderHealth</c>.
/// </summary>
public class AiProviderHealth(TimeProvider time)
{
    private readonly ConcurrentDictionary<string, (DateTimeOffset Until, int Status)> _blocked = new();

    /// <summary>Thời gian khóa theo mã HTTP: 402 hết tiền 6 giờ · 429 hết hạn mức 10 phút · 503 quá tải 1 phút; khác ⇒ không khóa.</summary>
    public static TimeSpan? BlockFor(int? httpStatus) => httpStatus switch
    {
        402 => TimeSpan.FromHours(6),
        429 => TimeSpan.FromMinutes(10),
        503 => TimeSpan.FromMinutes(1),
        _ => null,
    };

    public static string KeyFor(string provider, string model) => $"{provider}:{model}";

    /// <summary>Đang khóa ⇒ mã HTTP đã gây khóa (402 ⇒ báo "hết tiền" kể cả khi bỏ qua); không khóa ⇒ null.</summary>
    public int? BlockedStatus(string key) =>
        _blocked.TryGetValue(key, out var b) && time.GetUtcNow() < b.Until ? b.Status : null;

    public void Block(string key, TimeSpan duration, int status) => _blocked[key] = (time.GetUtcNow() + duration, status);
}
