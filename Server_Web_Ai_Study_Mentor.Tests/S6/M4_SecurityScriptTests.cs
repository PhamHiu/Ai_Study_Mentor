using Npgsql;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S6;

/// <summary>
/// DB riêng: migrate ⇒ 01 ⇒ 02 ⇒ 03 ⇒ <b>Storage giả tối thiểu</b> (như Supabase: <c>storage.buckets</c>, <c>storage.objects</c> bật RLS,
/// <c>storage.foldername</c>, <c>auth.uid()</c> đọc <c>request.jwt.claim.sub</c>, role <c>authenticated</c>) ⇒ 04.
/// Role <c>authenticated</c> là đối tượng của cả cluster ⇒ để lại trên PostgreSQL máy (NOLOGIN, vô hại).
/// </summary>
public sealed class SecurityFixture : IAsyncLifetime
{
    internal PostgresDatabase Db { get; private set; } = null!;
    internal PostgresDatabase NoStorageDb { get; private set; } = null!;

    public const string FakeStorage = """
        CREATE SCHEMA storage;
        CREATE TABLE storage.buckets (id text PRIMARY KEY, name text NOT NULL, public boolean NOT NULL DEFAULT false);
        CREATE TABLE storage.objects (id uuid PRIMARY KEY DEFAULT gen_random_uuid(), bucket_id text REFERENCES storage.buckets (id), name text NOT NULL);
        ALTER TABLE storage.objects ENABLE ROW LEVEL SECURITY;
        CREATE FUNCTION storage.foldername(name text) RETURNS text[] LANGUAGE sql IMMUTABLE AS
          $$ SELECT (string_to_array(name, '/'))[1:array_length(string_to_array(name, '/'), 1) - 1] $$;
        CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS
          $$ SELECT nullif(current_setting('request.jwt.claim.sub', true), '')::uuid $$;
        DO $$ BEGIN
          IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'authenticated') THEN CREATE ROLE authenticated NOLOGIN; END IF;
        END $$;
        GRANT USAGE ON SCHEMA storage, auth TO authenticated;
        GRANT SELECT, INSERT, UPDATE ON storage.objects TO authenticated;
        GRANT SELECT ON storage.buckets TO authenticated;
        """;

    public async Task InitializeAsync()
    {
        Db = await PostgresDatabase.CreateAsync();
        NoStorageDb = await PostgresDatabase.CreateAsync();
        foreach (var db in new[] { Db, NoStorageDb })
            foreach (var s in new[] { "01_auth_user_trigger.sql", "02_seed_data.sql", "03_sync_seq.sql" })
                await db.RunScriptAsync(s);
        await Db.ExecAsync(FakeStorage);
        await Db.RunScriptAsync("04_security.sql");
        await NoStorageDb.RunScriptAsync("04_security.sql");
    }

    public async Task DisposeAsync()
    {
        await Db.DisposeAsync();
        await NoStorageDb.DisposeAsync();
    }
}

/// <summary>S6-M4 — <c>Scripts/04_security.sql</c>: D7a (RLS mọi bảng public, không policy) + D7b (bucket <c>attachments</c> theo thư mục user) (11 Mục 3.8).</summary>
[Trait("Module", "S6-M4")]
[Trait("Task", "S6-M4-T1")]
public class M4_SecurityScriptTests(SecurityFixture fx) : IClassFixture<SecurityFixture>
{
    [Fact]
    public async Task ChayLaiDuoc()
    {
        await fx.Db.RunScriptAsync("04_security.sql");
        await fx.NoStorageDb.RunScriptAsync("04_security.sql");
    }

    [Theory]
    [InlineData(true)]
    [InlineData(false)]
    public async Task MoiBangPublic_BatRls_KhongPolicy(bool withStorage)
    {
        await using var c = await (withStorage ? fx.Db : fx.NoStorageDb).OpenConnectionAsync();

        Assert.Equal(0, await LongAsync(c,
            "SELECT count(*) FROM pg_class r JOIN pg_namespace n ON n.oid = r.relnamespace " +
            "WHERE n.nspname = 'public' AND r.relkind = 'r' AND NOT r.relrowsecurity"));
        Assert.True(await LongAsync(c, "SELECT count(*) FROM pg_class r JOIN pg_namespace n ON n.oid = r.relnamespace WHERE n.nspname = 'public' AND r.relkind = 'r'") >= 19);
        Assert.Equal(0, await LongAsync(c, "SELECT count(*) FROM pg_policies WHERE schemaname = 'public'")); // anon key không đọc / ghi được gì
    }

    [Fact]
    public async Task BucketAttachments_RiengTu_3Policy()
    {
        await using var c = await fx.Db.OpenConnectionAsync();

        Assert.Equal("false", (await ScalarAsync(c, "SELECT public::text FROM storage.buckets WHERE id = 'attachments'"))?.ToString());
        Assert.Equal(3, await LongAsync(c, "SELECT count(*) FROM pg_policies WHERE schemaname = 'storage' AND tablename = 'objects' AND policyname LIKE 'attachments_%'"));
    }

    /// <summary>Chạy <paramref name="sql"/> với quyền user app (role <c>authenticated</c>, <c>auth.uid() = sub</c>) ⇒ rollback.</summary>
    private async Task<Exception?> AsUserAsync(Guid sub, string sql)
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        await using var tx = await c.BeginTransactionAsync();
        try
        {
            await ExecAsync(c, $"SET LOCAL ROLE authenticated; SET LOCAL request.jwt.claim.sub = '{sub}'; {sql}");
            return null;
        }
        catch (PostgresException ex) { return ex; }
        finally { await tx.RollbackAsync(); }
    }

    [Fact]
    public async Task User_GhiDocThuMucCuaMinh_KhongDungThuMucNguoiKhac()
    {
        var me = Guid.NewGuid();
        var other = Guid.NewGuid();

        Assert.Null(await AsUserAsync(me, $"INSERT INTO storage.objects (bucket_id, name) VALUES ('attachments', '{me}/{Guid.NewGuid()}.jpg')"));
        Assert.NotNull(await AsUserAsync(me, $"INSERT INTO storage.objects (bucket_id, name) VALUES ('attachments', '{other}/x.jpg')"));
        Assert.NotNull(await AsUserAsync(me, "INSERT INTO storage.objects (bucket_id, name) VALUES ('attachments', 'x.jpg')")); // không thư mục

        // Đọc: chỉ thấy tệp trong thư mục của mình
        await using (var c = await fx.Db.OpenConnectionAsync())
            await ExecAsync(c, $"INSERT INTO storage.objects (bucket_id, name) VALUES ('attachments', '{other}/b.jpg'), ('attachments', '{me}/a.jpg')");
        await using var conn = await fx.Db.OpenConnectionAsync();
        await using var tx = await conn.BeginTransactionAsync();
        await ExecAsync(conn, $"SET LOCAL ROLE authenticated; SET LOCAL request.jwt.claim.sub = '{me}'");
        Assert.Equal(1, await LongAsync(conn, "SELECT count(*) FROM storage.objects"));
        await tx.RollbackAsync();
    }

    [Fact]
    public async Task User_UpsertTepCuaMinh_KhongDoiSangThuMucNguoiKhac()
    {
        var me = Guid.NewGuid();
        var name = $"{me}/{Guid.NewGuid()}.png";
        await using (var c = await fx.Db.OpenConnectionAsync())
            await ExecAsync(c, $"INSERT INTO storage.objects (bucket_id, name) VALUES ('attachments', '{name}')");

        Assert.Null(await AsUserAsync(me, $"UPDATE storage.objects SET name = name WHERE name = '{name}'")); // upsert = true
        Assert.NotNull(await AsUserAsync(me, $"UPDATE storage.objects SET name = '{Guid.NewGuid()}/x.png' WHERE name = '{name}'"));
    }

    [Fact]
    public async Task Server_VanPushPullDuocSauKhiBatRls()
    {
        var kit = new SyncTestKit(fx.Db);
        var (u, _) = await kit.CreateUserAsync();
        var uid = Guid.NewGuid();

        var push = await kit.PushAsync(u, SyncTestKit.Change(C.SyncEntity.Feedback, uid, 1,
            new { category = C.FeedbackCategory.Bug, content = "Sau RLS", createdAt = DateTime.UtcNow.ToString("O") }));

        Assert.Equal(C.PushStatus.Applied, Assert.Single(push.Results).Status);
        Assert.Equal(uid.ToString(), Assert.Single((await kit.PullAsync(u, C.SyncEntity.Feedback)).Items).Uid);
    }
}
