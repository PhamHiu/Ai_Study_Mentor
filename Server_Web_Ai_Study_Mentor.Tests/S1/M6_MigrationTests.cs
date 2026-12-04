using Microsoft.EntityFrameworkCore;
using Npgsql;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;

namespace Server_Web_Ai_Study_Mentor.Tests.S1;

/// <summary>S1-M6-T1 — migration AddSyncTables áp được và khớp model.</summary>
[Collection("db")]
[Trait("Module", "S1-M6")]
[Trait("Task", "S1-M6-T1")]
public class M6_MigrationTests(PostgresFixture fx)
{
    [Fact]
    public async Task Migration_ApVaoDbTrong_Co19Bang()
    {
        await using var conn = await fx.Db.OpenConnectionAsync();
        await using var cmd = new NpgsqlCommand(
            "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public' AND table_name <> '__EFMigrationsHistory'", conn);
        var tables = new List<string>();
        await using (var r = await cmd.ExecuteReaderAsync())
            while (await r.ReadAsync()) tables.Add(r.GetString(0));

        string[] expected =
        [
            "users", "conversations", "messages", "conversation_summary", "games", "quizzes", "questions",
            "quiz_attempts", "quiz_answers", "xp_ledger", "level_rewards", "user_level_rewards", "notifications",
            "ai_usage_logs", "feedback", "app_settings", "ai_models", "sync_logs", "audit_logs"
        ];
        Assert.Equal(expected.Order(), tables.Order());
    }

    [Fact]
    public void Migration_KhongConThayDoiChuaSinh() // lưới an toàn cho việc test DB bỏ qua PendingModelChangesWarning
    {
        using var ctx = ModelFactory.CreateContext(fx.Db.ConnectionString);
        Assert.False(ctx.Database.HasPendingModelChanges(), "Model đã đổi nhưng chưa sinh migration");
    }

    [Fact]
    public async Task Migration_Du5Migration_DaApHet()
    {
        await using var ctx = ModelFactory.CreateContext(fx.Db.ConnectionString);
        var names = ctx.Database.GetMigrations().Select(m => m[(m.IndexOf('_') + 1)..]).ToArray();
        Assert.Equal(["InitUsers", "AddSyncTables", "AddModelPricePerRequest", "AddAuditLog", "AddUsageKeyRef"], names);
        Assert.Empty(await ctx.Database.GetPendingMigrationsAsync());
    }
}

/// <summary>S1-M6-T2 — ràng buộc chạy đúng trên PostgreSQL (mỗi test rollback, không làm bẩn DB chung).</summary>
[Collection("db")]
[Trait("Module", "S1-M6")]
[Trait("Task", "S1-M6-T2")]
public class M6_ConstraintTests(PostgresFixture fx)
{
    private const string UniqueViolation = "23505";
    private const string FkViolation = "23503";

    private static async Task AssertSqlStateAsync(string sqlState, Func<Task> action) =>
        Assert.Equal(sqlState, (await Assert.ThrowsAsync<PostgresException>(action)).SqlState);

    [Fact]
    public Task Uid_Trung_BiChan() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var u = await UserAsync(c);
        var uid = Guid.NewGuid();
        await ConversationAsync(c, u, uid);
        await AssertSqlStateAsync(UniqueViolation, () => ConversationAsync(c, u, uid));
    });

    [Fact]
    public Task XoaUser_XoaHetDuLieuCuaUser() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var u = await UserAsync(c);
        var admin = await UserAsync(c);
        var conv = await ConversationAsync(c, u);
        await MessageAsync(c, conv);
        await SummaryAsync(c, conv);
        var game = await GameAsync(c, u, conv);
        var quiz = await QuizAsync(c, u, game);
        var question = await QuestionAsync(c, quiz);
        var attempt = await AttemptAsync(c, u, quiz);
        await AnswerAsync(c, attempt, question);
        await XpAsync(c, u);
        await UserRewardAsync(c, u, await LevelRewardAsync(c));
        await NotificationAsync(c, u, admin);
        await AiUsageAsync(c, u);
        await FeedbackAsync(c, u);
        await SyncLogAsync(c, u);

        await ExecAsync(c, $"DELETE FROM users WHERE user_id = {u}");

        foreach (var table in new[] { "conversations", "messages", "conversation_summary", "games", "quizzes", "questions",
                     "quiz_attempts", "quiz_answers", "xp_ledger", "user_level_rewards", "notifications", "ai_usage_logs",
                     "feedback", "sync_logs" })
            Assert.Equal(0L, await CountAsync(c, table));
        Assert.Equal(1L, await CountAsync(c, "level_rewards")); // danh mục chung không mất
    });

    [Fact]
    public Task XoaAdmin_ThongBaoVaSettingGiuLai_CotNguoiTaoNull() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var u = await UserAsync(c);
        var admin = await UserAsync(c);
        var n = await NotificationAsync(c, u, admin);
        await AppSettingAsync(c, "test.key", "1", admin);

        await ExecAsync(c, $"DELETE FROM users WHERE user_id = {admin}");

        Assert.Equal(1L, await CountAsync(c, "notifications", $"notification_id = {n} AND created_by_admin IS NULL"));
        Assert.Equal(1L, await CountAsync(c, "app_settings", "setting_key = 'test.key' AND updated_by IS NULL"));
    });

    [Fact]
    public Task XoaGame_XoaQuizQuestionAttemptAnswer() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var u = await UserAsync(c);
        var game = await GameAsync(c, u);
        var quiz = await QuizAsync(c, u, game);
        var question = await QuestionAsync(c, quiz);
        await AnswerAsync(c, await AttemptAsync(c, u, quiz), question);

        await ExecAsync(c, $"DELETE FROM games WHERE game_id = {game}");

        foreach (var table in new[] { "quizzes", "questions", "quiz_attempts", "quiz_answers" })
            Assert.Equal(0L, await CountAsync(c, table));
    });

    [Fact]
    public Task XoaConversation_XoaMessageSummary_GameGiuLai() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var u = await UserAsync(c);
        var conv = await ConversationAsync(c, u);
        await MessageAsync(c, conv);
        await SummaryAsync(c, conv);
        var game = await GameAsync(c, u, conv);

        await ExecAsync(c, $"DELETE FROM conversations WHERE conversation_id = {conv}");

        Assert.Equal(0L, await CountAsync(c, "messages"));
        Assert.Equal(0L, await CountAsync(c, "conversation_summary"));
        Assert.Equal(1L, await CountAsync(c, "games", $"game_id = {game} AND conversation_id IS NULL"));
    });

    [Fact]
    public Task XoaLevelReward_DangDuocDung_BiChan() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var reward = await LevelRewardAsync(c);
        await UserRewardAsync(c, await UserAsync(c), reward);
        await AssertSqlStateAsync(FkViolation, () => ExecAsync(c, $"DELETE FROM level_rewards WHERE reward_id = {reward}"));
    });

    [Fact]
    public Task XoaAiModel_LogGiuLai_ModelIdNull() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var model = await AiModelAsync(c);
        var log = await AiUsageAsync(c, await UserAsync(c), model);

        await ExecAsync(c, $"DELETE FROM ai_models WHERE model_id = {model}");

        Assert.Equal(1L, await CountAsync(c, "ai_usage_logs", $"id = {log} AND model_id IS NULL"));
    });

    [Fact]
    public Task RewardTrung_CungUser_BiChan() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var u = await UserAsync(c);
        var reward = await LevelRewardAsync(c);
        await UserRewardAsync(c, u, reward);
        await AssertSqlStateAsync(UniqueViolation, () => UserRewardAsync(c, u, reward));
    });

    [Fact]
    public Task RequestIdTrung_CungConversation_BiChan() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var conv = await ConversationAsync(c, await UserAsync(c));
        var requestId = Guid.NewGuid();
        await MessageAsync(c, conv, requestId);
        await AssertSqlStateAsync(UniqueViolation, () => MessageAsync(c, conv, requestId));
    });

    [Fact]
    public Task RequestIdNull_NhieuDong_DuocPhep() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var conv = await ConversationAsync(c, await UserAsync(c));
        await MessageAsync(c, conv);
        await MessageAsync(c, conv); // tin nhắn AI không có request_id
        Assert.Equal(2L, await CountAsync(c, "messages", $"conversation_id = {conv}"));
    });

    [Fact]
    public Task AiModelTrung_ProviderModel_BiChan() => fx.Db.ExecInRollbackAsync(async c =>
    {
        await AiModelAsync(c, "deepseek", "deepseek-v4.1-flash");
        await AssertSqlStateAsync(UniqueViolation, () => AiModelAsync(c, "deepseek", "deepseek-v4.1-flash"));
    });

    [Fact]
    public Task MacDinh_KhiInsertToiThieu() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var u = await UserAsync(c);
        var conv = await ConversationAsync(c, u);
        var msg = await MessageAsync(c, conv);
        var quiz = await QuizAsync(c, u, await GameAsync(c, u));
        var question = await QuestionAsync(c, quiz);
        var fb = await FeedbackAsync(c, u);
        var noti = await NotificationAsync(c, u);
        var usage = await AiUsageAsync(c, u);
        var reward = await UserRewardAsync(c, u, await LevelRewardAsync(c));
        var model = await AiModelAsync(c);

        Assert.Equal(1L, await CountAsync(c, "conversations",
            $"conversation_id = {conv} AND row_version = 1 AND sync_seq = 0 AND is_deleted = false AND deleted_at IS NULL " +
            "AND is_favorite = false AND created_at > now() - interval '1 minute'"));
        Assert.Equal(1L, await CountAsync(c, "messages", $"message_id = {msg} AND bookmark = false"));
        Assert.Equal(1L, await CountAsync(c, "questions", $"question_id = {question} AND accepted_answers = '[]'::jsonb"));
        Assert.Equal(1L, await CountAsync(c, "feedback", $"id = {fb} AND status = 'new' AND admin_note IS NULL"));
        Assert.Equal(1L, await CountAsync(c, "notifications", $"notification_id = {noti} AND is_read = false AND status = 'sent'"));
        Assert.Equal(1L, await CountAsync(c, "ai_usage_logs",
            $"id = {usage} AND cost_usd = 0 AND input_tokens = 0 AND output_tokens = 0 AND model_id IS NULL"));
        Assert.Equal(1L, await CountAsync(c, "user_level_rewards", $"id = {reward} AND status = 'unclaimed'"));
        Assert.Equal(1L, await CountAsync(c, "ai_models",
            $"model_id = {model} AND api_key = '' AND input_price_per_1m = 0 AND output_price_per_1m = 0"));
        Assert.Equal(1L, await CountAsync(c, "users", $"user_id = {u} AND sync_seq = 0 AND row_version = 1"));
    });

    [Fact]
    public async Task EF_GhiDocLai_DateTimeUtc_Jsonb_Decimal()
    {
        await using var conn = await fx.Db.OpenConnectionAsync();
        await using var tx = await conn.BeginTransactionAsync();
        var options = new DbContextOptionsBuilder<Server_Web_Ai_Study_Mentor.MentorDB.MentorDbContext>()
            .UseNpgsql(conn).UseSnakeCaseNamingConvention().Options;
        await using var ctx = new Server_Web_Ai_Study_Mentor.MentorDB.MentorDbContext(options);
        await ctx.Database.UseTransactionAsync(tx);

        var userId = await UserAsync(conn);
        var created = new DateTime(2026, 11, 21, 3, 4, 5, DateTimeKind.Utc);
        var conv = new Conversation { UserId = userId, Uid = Guid.NewGuid(), Title = "Phương trình", CreatedAt = created, UpdatedAt = created };
        ctx.Conversations.Add(conv);
        ctx.AppSettings.Add(new AppSetting { SettingKey = "test.list", SettingValue = "[100, 250]", UpdatedAt = created });
        ctx.AiModels.Add(new AiModel { Provider = "vilao", Model = "m-ef", BaseUrl = "https://api.vilao.ai/v1", InputPricePer1M = 0.1234m });
        await ctx.SaveChangesAsync();
        ctx.ChangeTracker.Clear();

        var loaded = await ctx.Conversations.SingleAsync(x => x.ConversationId == conv.ConversationId);
        Assert.Equal(created, loaded.CreatedAt);
        Assert.Equal(DateTimeKind.Utc, loaded.CreatedAt.Kind);
        Assert.Equal(1L, loaded.RowVersion); // default DB
        Assert.Equal("[100, 250]", (await ctx.AppSettings.SingleAsync(x => x.SettingKey == "test.list")).SettingValue);
        Assert.Equal(0.1234m, (await ctx.AiModels.SingleAsync(x => x.Model == "m-ef")).InputPricePer1M);

        await tx.RollbackAsync();
    }
}
