using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class UnitOfWork(MentorDbContext db) : IUnitOfWork
{
    public Task<int> SaveChangesAsync(CancellationToken ct = default) => db.SaveChangesAsync(ct);

    public async Task ExecuteForUserAsync(long userId, Func<Task> action, CancellationToken ct = default)
    {
        await using var tx = await db.Database.BeginTransactionAsync(ct);
        // Khóa tự nhả khi transaction kết thúc (commit hoặc rollback).
        await db.Database.ExecuteSqlInterpolatedAsync($"SELECT pg_advisory_xact_lock({userId})", ct);
        await action();
        await tx.CommitAsync(ct);
    }
}
