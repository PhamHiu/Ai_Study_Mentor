using Microsoft.EntityFrameworkCore;
using Npgsql;
using Server_Web_Ai_Study_Mentor.MentorDB;

namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>
/// 1 DB tạm dùng chung cho collection <c>seeded-db</c>: migrate ⇒ 01 ⇒ 02 ⇒ 03 (đúng thứ tự chạy trên Supabase) —
/// có seed cấu hình + trigger <c>sync_seq</c> / <c>config.version</c>. Test Repository / Service (S3+) chạy trong
/// <see cref="SeededDbExtensions.ExecInRollbackAsync"/> để không làm bẩn DB chung.
/// </summary>
public sealed class SeededDbFixture : IAsyncLifetime
{
    internal PostgresDatabase Db { get; private set; } = null!;

    public async Task InitializeAsync()
    {
        Db = await PostgresDatabase.CreateAsync();
        foreach (var s in new[] { "01_auth_user_trigger.sql", "02_seed_data.sql", "03_sync_seq.sql" })
            await Db.RunScriptAsync(s);
    }

    public async Task DisposeAsync() => await Db.DisposeAsync();
}

[CollectionDefinition("seeded-db")]
public sealed class SeededDbCollection : ICollectionFixture<SeededDbFixture>;

internal static class SeededDbExtensions
{
    /// <summary>
    /// Chạy <paramref name="action"/> với 1 kết nối SQL + 1 <see cref="MentorDbContext"/> dùng CHUNG transaction
    /// (dữ liệu chèn bằng SQL thấy được qua EF và ngược lại) ⇒ ROLLBACK khi xong.
    /// </summary>
    public static async Task ExecInRollbackAsync(this PostgresDatabase db, Func<NpgsqlConnection, MentorDbContext, Task> action)
    {
        await using var conn = await db.OpenConnectionAsync();
        await using var tx = await conn.BeginTransactionAsync();
        await using var ctx = new MentorDbContext(new DbContextOptionsBuilder<MentorDbContext>()
            .UseNpgsql(conn).UseSnakeCaseNamingConvention().Options);
        await ctx.Database.UseTransactionAsync(tx);
        try { await action(conn, ctx); }
        finally { await tx.RollbackAsync(); }
    }
}
