using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Diagnostics;
using Npgsql;
using Server_Web_Ai_Study_Mentor.MentorDB;

namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>
/// 1 database PostgreSQL tạm cho test: tạo mới ⇒ schema <c>auth</c> giả (thay Supabase Auth) ⇒ áp migration EF.
/// Dispose ⇒ xóa database. Script SQL của server chạy bằng <see cref="RunScriptAsync"/>.
/// </summary>
internal sealed class PostgresDatabase : IAsyncDisposable
{
    public string Name { get; }
    public string ConnectionString { get; }

    private PostgresDatabase(string name, string connectionString)
    {
        Name = name;
        ConnectionString = connectionString;
    }

    public static async Task<PostgresDatabase> CreateAsync()
    {
        var name = $"aism_test_{Guid.NewGuid():N}";
        await ExecAdminAsync($"CREATE DATABASE \"{name}\"");

        var connectionString = new NpgsqlConnectionStringBuilder(TestConfig.AdminConnectionString)
        {
            Database = name,
            Pooling = false // không giữ kết nối ⇒ DROP DATABASE không bị chặn
        }.ConnectionString;
        var db = new PostgresDatabase(name, connectionString);

        try
        {
            // Supabase có sẵn auth.users; DB thường thì tạo bản tối thiểu đủ cho 01_auth_user_trigger.sql
            await db.ExecAsync("""
                CREATE SCHEMA auth;
                CREATE TABLE auth.users (id uuid PRIMARY KEY, email text, raw_user_meta_data jsonb);
                """);
            // Áp các migration đang có. Bỏ qua PendingModelChangesWarning: trong S1 model đổi dần (M1–M5) trước khi
            // sinh migration (M6). Sửa model mà quên sinh migration vẫn bị bắt bởi test M6 Migration_KhongConThayDoiChuaSinh.
            await using var ctx = new MentorDbContext(new DbContextOptionsBuilder<MentorDbContext>()
                .UseNpgsql(connectionString)
                .UseSnakeCaseNamingConvention()
                .ConfigureWarnings(w => w.Ignore(RelationalEventId.PendingModelChangesWarning))
                .Options);
            await ctx.Database.MigrateAsync();
        }
        catch
        {
            await db.DisposeAsync();
            throw;
        }
        return db;
    }

    public async Task<NpgsqlConnection> OpenConnectionAsync()
    {
        var conn = new NpgsqlConnection(ConnectionString);
        await conn.OpenAsync();
        return conn;
    }

    public async Task ExecAsync(string sql)
    {
        await using var conn = await OpenConnectionAsync();
        await using var cmd = new NpgsqlCommand(sql, conn);
        await cmd.ExecuteNonQueryAsync();
    }

    /// <summary>Chạy 1 file trong <c>MentorDB/Scripts/</c> (được chép sang thư mục <c>Scripts/</c> khi build test).</summary>
    public async Task RunScriptAsync(string fileName) => await ExecAsync(ReadScript(fileName));

    /// <summary>Nội dung 1 script — để chạy trên kết nối / transaction của test.</summary>
    public static string ReadScript(string fileName) =>
        File.ReadAllText(Path.Combine(AppContext.BaseDirectory, "Scripts", fileName));

    /// <summary>Chạy <paramref name="action"/> trong 1 transaction rồi ROLLBACK — dữ liệu test không ở lại DB.</summary>
    public async Task ExecInRollbackAsync(Func<NpgsqlConnection, Task> action)
    {
        await using var conn = await OpenConnectionAsync();
        await using var tx = await conn.BeginTransactionAsync();
        try { await action(conn); }
        finally { await tx.RollbackAsync(); }
    }

    public async Task<bool> TableExistsAsync(string schema, string table)
    {
        await using var conn = await OpenConnectionAsync();
        await using var cmd = new NpgsqlCommand(
            "SELECT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = @s AND table_name = @t)", conn);
        cmd.Parameters.AddWithValue("s", schema);
        cmd.Parameters.AddWithValue("t", table);
        return (bool)(await cmd.ExecuteScalarAsync())!;
    }

    public async ValueTask DisposeAsync() =>
        await ExecAdminAsync($"DROP DATABASE IF EXISTS \"{Name}\" WITH (FORCE)");

    private static async Task ExecAdminAsync(string sql)
    {
        await using var conn = new NpgsqlConnection(TestConfig.AdminConnectionString);
        await conn.OpenAsync();
        await using var cmd = new NpgsqlCommand(sql, conn);
        await cmd.ExecuteNonQueryAsync();
    }
}
