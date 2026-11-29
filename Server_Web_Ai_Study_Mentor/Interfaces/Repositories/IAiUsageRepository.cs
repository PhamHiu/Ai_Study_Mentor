namespace Server_Web_Ai_Study_Mentor.Interfaces.Repositories;

/// <summary>Truy vấn riêng của <c>ai_usage_logs</c> cho AI qua server (thêm / sửa dùng <c>ISyncRowRepository&lt;AiUsageLog&gt;</c>).</summary>
public interface IAiUsageRepository
{
    /// <summary>Số dòng <c>status = success</c> của <paramref name="userId"/> thuộc <paramref name="features"/>, tạo từ <paramref name="sinceUtc"/> (đếm quota).</summary>
    Task<int> CountSuccessSinceAsync(long userId, IReadOnlyCollection<string> features, DateTime sinceUtc, CancellationToken ct = default);
}
