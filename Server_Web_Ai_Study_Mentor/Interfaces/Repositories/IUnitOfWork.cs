namespace Server_Web_Ai_Study_Mentor.Interfaces.Repositories;

/// <summary>Lưu thay đổi + chạy lệnh ghi theo user (luật L2, L7 — 05 Mục 5.6, 11 Mục 2.4).</summary>
public interface IUnitOfWork
{
    Task<int> SaveChangesAsync(CancellationToken ct = default);

    /// <summary>
    /// Chạy <paramref name="action"/> trong 1 transaction + <c>pg_advisory_xact_lock(userId)</c>:
    /// các lệnh ghi của cùng 1 user chạy lần lượt ⇒ <c>sync_seq</c> tăng đúng thứ tự commit.
    /// <paramref name="action"/> tự gọi <see cref="SaveChangesAsync"/>.
    /// </summary>
    Task ExecuteForUserAsync(long userId, Func<Task> action, CancellationToken ct = default);
}
