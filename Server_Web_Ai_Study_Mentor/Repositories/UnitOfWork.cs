using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class UnitOfWork(MentorDbContext db) : IUnitOfWork
{
    public Task<int> SaveChangesAsync(CancellationToken ct = default) => db.SaveChangesAsync(ct);

    public Task ExecuteForUserAsync(long userId, Func<Task> action, CancellationToken ct = default) =>
        ExecuteForUserAsync(userId, async () => { await action(); return true; }, ct);

    public async Task<T> ExecuteForUserAsync<T>(long userId, Func<Task<T>> action, CancellationToken ct = default)
    {
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        // Khóa tự nhả khi transaction kết thúc (commit hoặc rollback).
        await db.Database.ExecuteSqlInterpolatedAsync($"SELECT pg_advisory_xact_lock({userId})", ct);
        var result = await action();
        await tx.CommitAsync(ct);
        return result;
    }

    public void ClearChanges() => db.ChangeTracker.Clear();
}
