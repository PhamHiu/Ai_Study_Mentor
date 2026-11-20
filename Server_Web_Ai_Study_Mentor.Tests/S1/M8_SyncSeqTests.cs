using Microsoft.EntityFrameworkCore;
using Npgsql;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;

namespace Server_Web_Ai_Study_Mentor.Tests.S1;

/// <summary>DB riêng cho M8: migrate ⇒ 01 ⇒ 02 ⇒ 03 (đúng thứ tự chạy trên Supabase).</summary>
public sealed class SyncSeqFixture : IAsyncLifetime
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

internal static class SyncTables
{
    /// <summary><c>users</c> + 9 bảng đồng bộ — mỗi bảng có trigger gán <c>sync_seq</c>.</summary>
    public static readonly string[] All =
    [
        "users", "conversations", "messages", "games", "quiz_attempts", "xp_ledger",
        "user_level_rewards", "notifications", "ai_usage_logs", "feedback"
    ];

    public static TheoryData<string> Data => [.. All];

    /// <summary>Chèn 1 dòng (kèm dòng cha cần thiết) ⇒ (cột khóa chính, id).</summary>
    public static async Task<(string Pk, long Id)> InsertAsync(NpgsqlConnection c, string table)
    {
        if (table == "users") return ("user_id", await UserAsync(c));
        var u = await UserAsync(c);
        return table switch
        {
            "conversations" => ("conversation_id", await ConversationAsync(c, u)),
            "messages" => ("message_id", await MessageAsync(c, await ConversationAsync(c, u))),
            "games" => ("game_id", await GameAsync(c, u)),
            "quiz_attempts" => ("attempt_id", await AttemptAsync(c, u, await QuizAsync(c, u, await GameAsync(c, u)))),
            "xp_ledger" => ("id", await XpAsync(c, u)),
            "user_level_rewards" => ("id", await UserRewardAsync(c, u, await LevelRewardAsync(c))),
            "notifications" => ("notification_id", await NotificationAsync(c, u)),
            "ai_usage_logs" => ("id", await AiUsageAsync(c, u)),
            "feedback" => ("id", await FeedbackAsync(c, u)),
            _ => throw new ArgumentException(table)
        };
    }

    public static Task<long> SeqAsync(NpgsqlConnection c, string table, string pk, long id) =>
        LongAsync(c, $"SELECT sync_seq FROM {table} WHERE {pk} = {id}");
}

/// <summary>S1-M8-T1 — trigger <c>sync_seq</c> (11 Mục 2.4; D1).</summary>
[Trait("Module", "S1-M8")]
[Trait("Task", "S1-M8-T1")]
public class M8_SyncSeqTests(SyncSeqFixture fx) : IClassFixture<SyncSeqFixture>
{
    [Theory]
    [MemberData(nameof(SyncTables.Data), MemberType = typeof(SyncTables))]
    public Task Insert_GanSyncSeq(string table) => fx.Db.ExecInRollbackAsync(async c =>
    {
        var (pk, id) = await SyncTables.InsertAsync(c, table);
        Assert.True(await SyncTables.SeqAsync(c, table, pk, id) > 0);
    });

    [Theory]
    [MemberData(nameof(SyncTables.Data), MemberType = typeof(SyncTables))]
    public Task Update_TangSyncSeq(string table) => fx.Db.ExecInRollbackAsync(async c =>
    {
        var (pk, id) = await SyncTables.InsertAsync(c, table);
        var before = await SyncTables.SeqAsync(c, table, pk, id);
        await ExecAsync(c, $"UPDATE {table} SET row_version = row_version + 1 WHERE {pk} = {id}");
        Assert.True(await SyncTables.SeqAsync(c, table, pk, id) > before);
    });

    [Theory] // D1: server "chạm" bản ghi khi IGNORED ⇒ có seq mới
    [MemberData(nameof(SyncTables.Data), MemberType = typeof(SyncTables))]
    public Task Touch_TangSyncSeq(string table) => fx.Db.ExecInRollbackAsync(async c =>
    {
        var (pk, id) = await SyncTables.InsertAsync(c, table);
        var before = await SyncTables.SeqAsync(c, table, pk, id);
        await ExecAsync(c, $"UPDATE {table} SET row_version = row_version WHERE {pk} = {id}");
        Assert.True(await SyncTables.SeqAsync(c, table, pk, id) > before);
    });

    [Fact]
    public Task SyncSeq_TangToanCuc_QuaNhieuBang() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var u = await UserAsync(c);
        var s1 = await SyncTables.SeqAsync(c, "conversations", "conversation_id", await ConversationAsync(c, u));
        var s2 = await SyncTables.SeqAsync(c, "xp_ledger", "id", await XpAsync(c, u));
        var s3 = await SyncTables.SeqAsync(c, "feedback", "id", await FeedbackAsync(c, u));
        Assert.True(s1 < s2 && s2 < s3, $"seq phải tăng dần: {s1}, {s2}, {s3}");
    });

    [Fact]
    public async Task EF_SaveChanges_DocLaiSyncSeq_TouchBangExecuteUpdate()
    {
        await using var conn = await fx.Db.OpenConnectionAsync();
        await using var tx = await conn.BeginTransactionAsync();
        await using var ctx = new MentorDbContext(new DbContextOptionsBuilder<MentorDbContext>()
            .UseNpgsql(conn).UseSnakeCaseNamingConvention().Options);
        await ctx.Database.UseTransactionAsync(tx);

        var conv = new Conversation
        {
            UserId = await UserAsync(conn), Uid = Guid.NewGuid(),
            CreatedAt = DateTime.UtcNow, UpdatedAt = DateTime.UtcNow
        };
        ctx.Conversations.Add(conv);
        await ctx.SaveChangesAsync();
        Assert.True(conv.SyncSeq > 0, "EF phải đọc lại sync_seq trigger gán (ValueGeneratedOnAddOrUpdate)");

        var before = conv.SyncSeq;
        await ctx.Conversations.Where(x => x.ConversationId == conv.ConversationId)
            .ExecuteUpdateAsync(s => s.SetProperty(x => x.RowVersion, x => x.RowVersion)); // cách S4 sẽ "chạm" (D1)
        Assert.True(await SyncTables.SeqAsync(conn, "conversations", "conversation_id", conv.ConversationId) > before);

        await tx.RollbackAsync();
    }

    [Fact]
    public async Task ChiBangDongBo_CoTriggerSyncSeq()
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        await using var cmd = new NpgsqlCommand(
            "SELECT c.relname FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid " +
            "WHERE NOT t.tgisinternal AND t.tgname LIKE 'trg_%_sync_seq'", c);
        var tables = new List<string>();
        await using (var r = await cmd.ExecuteReaderAsync())
            while (await r.ReadAsync()) tables.Add(r.GetString(0));
        Assert.Equal(SyncTables.All.Order(), tables.Order());
    }
}

/// <summary>S1-M8-T2 — trigger tăng <c>config.version</c> (05 Mục 5.7).</summary>
[Trait("Module", "S1-M8")]
[Trait("Task", "S1-M8-T2")]
public class M8_ConfigVersionTests(SyncSeqFixture fx) : IClassFixture<SyncSeqFixture>
{
    // Sequence không rollback ⇒ so với last_value ngay trước lệnh thay vì số tuyệt đối
    private static Task<long> SeqLastAsync(NpgsqlConnection c) => LongAsync(c, "SELECT last_value FROM config_version_seq");
    private static Task<long> VersionAsync(NpgsqlConnection c) =>
        LongAsync(c, "SELECT (setting_value #>> '{}')::bigint FROM app_settings WHERE setting_key = 'config.version'");

    private Task AssertBump1Async(string sql) => fx.Db.ExecInRollbackAsync(async c =>
    {
        var last = await SeqLastAsync(c);
        await ExecAsync(c, sql);
        Assert.Equal(last + 1, await VersionAsync(c));
        Assert.Equal(last + 1, await SeqLastAsync(c)); // đúng 1 lần nextval
    });

    [Fact]
    public Task SuaAppSetting_TangVersion1() =>
        AssertBump1Async("UPDATE app_settings SET setting_value = '31' WHERE setting_key = 'quota.chat_per_day'");

    [Fact]
    public Task ThemAppSetting_TangVersion1() =>
        AssertBump1Async("INSERT INTO app_settings (setting_key, setting_value) VALUES ('quota.test', '1')");

    [Fact]
    public Task SuaLevelReward_TangVersion1() =>
        AssertBump1Async("UPDATE level_rewards SET reward_name = 'Đổi tên' WHERE reward_id = 1");

    [Fact]
    public Task SuaAiModel_TangVersion1() =>
        AssertBump1Async("UPDATE ai_models SET base_url = 'https://api.khac.vn/v1' WHERE model = 'deepseek-v4.1-flash'");

    [Fact]
    public Task MotLenhSuaNhieuDong_ChiTang1() => // trigger theo câu lệnh, không theo dòng
        AssertBump1Async("UPDATE ai_models SET input_price_per_1m = 0.5");

    [Fact]
    public Task SuaBangKhac_KhongTangVersion() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var last = await SeqLastAsync(c);
        await FeedbackAsync(c, await UserAsync(c));
        Assert.Equal(last, await SeqLastAsync(c));
    });

    [Fact]
    public async Task SeqBatDauSauVersionDangCo()
    {
        await using var db = await PostgresDatabase.CreateAsync();
        await db.RunScriptAsync("01_auth_user_trigger.sql");
        await db.RunScriptAsync("02_seed_data.sql");
        await db.ExecAsync("UPDATE app_settings SET setting_value = '7' WHERE setting_key = 'config.version'");
        await db.RunScriptAsync("03_sync_seq.sql");

        await db.ExecAsync("UPDATE app_settings SET setting_value = '40' WHERE setting_key = 'quota.chat_per_day'");

        await using var c = await db.OpenConnectionAsync();
        Assert.Equal(8L, await VersionAsync(c));
    }
}

/// <summary>S1-M8-T3 — script chạy lại được + kiểm lại 01 khi có trigger sync_seq.</summary>
[Trait("Module", "S1-M8")]
[Trait("Task", "S1-M8-T3")]
public class M8_ScriptRerunTests(SyncSeqFixture fx) : IClassFixture<SyncSeqFixture>
{
    private static Task<long> TriggerCountAsync(NpgsqlConnection c, string table, string nameLike) => LongAsync(c,
        "SELECT count(*) FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid " +
        $"WHERE NOT t.tgisinternal AND c.relname = '{table}' AND t.tgname LIKE '{nameLike}'");

    [Fact]
    public Task Script03_ChayLan2_KhongLoi_KhongTrungTrigger() => fx.Db.ExecInRollbackAsync(async c =>
    {
        await ExecAsync(c, PostgresDatabase.ReadScript("03_sync_seq.sql"));

        foreach (var t in SyncTables.All)
            Assert.Equal(1L, await TriggerCountAsync(c, t, "trg_%_sync_seq"));
        Assert.Equal(1L, await TriggerCountAsync(c, "app_settings", "trg_%_version"));
        Assert.Equal(1L, await TriggerCountAsync(c, "level_rewards", "trg_%_version"));
        Assert.Equal(1L, await TriggerCountAsync(c, "ai_models", "trg_%_version"));
    });

    [Fact]
    public Task Script01_TaoUser_CoSyncSeq() => fx.Db.ExecInRollbackAsync(async c =>
    {
        await ExecAsync(c,
            "INSERT INTO auth.users (id, email, raw_user_meta_data) VALUES (gen_random_uuid(), 'moi@test.vn', '{\"full_name\":\"Học sinh Mới\"}')");
        Assert.Equal(1L, await CountAsync(c, "users",
            "email = 'moi@test.vn' AND role = 'student' AND status = 'active' AND display_name = 'Học sinh Mới' AND sync_seq > 0"));
    });

    [Fact]
    public Task Script01_ChayLan2_KhongLoi() => fx.Db.ExecInRollbackAsync(async c =>
    {
        await ExecAsync(c, PostgresDatabase.ReadScript("01_auth_user_trigger.sql"));
        // trigger nằm trên auth.users (không phải public.users) — đếm theo schema auth
        Assert.Equal(1L, await LongAsync(c,
            "SELECT count(*) FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid JOIN pg_namespace n ON n.oid = c.relnamespace " +
            "WHERE n.nspname = 'auth' AND c.relname = 'users' AND t.tgname = 'on_auth_user_created'"));
    });
}
