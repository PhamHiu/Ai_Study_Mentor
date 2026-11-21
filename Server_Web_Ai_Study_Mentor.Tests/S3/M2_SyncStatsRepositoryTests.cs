using Npgsql;
using Server_Web_Ai_Study_Mentor.Repositories;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;
using E = Server_Web_Ai_Study_Mentor.Helpers.AppConstants.SyncEntity;

namespace Server_Web_Ai_Study_Mentor.Tests.S3;

/// <summary>S3-M2 — <c>latestSeq</c>: <c>MAX(sync_seq)</c> từng loại của user (05 Mục 5.7, 11 Mục 3.10).</summary>
[Collection("seeded-db")]
[Trait("Module", "S3-M2")]
[Trait("Task", "S3-M2-T1")]
public class M2_SyncStatsRepositoryTests(SeededDbFixture fx)
{
    public static TheoryData<string> Entities => [.. E.Order];

    /// <summary>Ghi 1 bản ghi loại <paramref name="entity"/> của user ⇒ <c>sync_seq</c> trigger vừa gán.</summary>
    private static async Task<long> WriteAsync(NpgsqlConnection c, string entity, long u)
    {
        var (table, pk, id) = entity switch
        {
            // profile = dòng users của chính user ⇒ "ghi" = UPDATE
            E.Profile => ("users", "user_id", await TouchUserAsync(c, u)),
            E.Conversation => ("conversations", "conversation_id", await ConversationAsync(c, u)),
            E.Message => ("messages", "message_id", await MessageAsync(c, await ConversationAsync(c, u))),
            E.Game => ("games", "game_id", await GameAsync(c, u)),
            E.Attempt => ("quiz_attempts", "attempt_id", await AttemptAsync(c, u, await QuizAsync(c, u, await GameAsync(c, u)))),
            E.Xp => ("xp_ledger", "id", await XpAsync(c, u)),
            E.AiUsage => ("ai_usage_logs", "id", await AiUsageAsync(c, u)),
            E.UserReward => ("user_level_rewards", "id", await UserRewardAsync(c, u, await LevelRewardAsync(c))),
            E.Notification => ("notifications", "notification_id", await NotificationAsync(c, u)),
            E.Feedback => ("feedback", "id", await FeedbackAsync(c, u)),
            _ => throw new ArgumentException(entity)
        };
        return await LongAsync(c, $"SELECT sync_seq FROM {table} WHERE {pk} = {id}");
    }

    private static async Task<long> TouchUserAsync(NpgsqlConnection c, long u)
    {
        await ExecAsync(c, $"UPDATE users SET row_version = row_version WHERE user_id = {u}");
        return u;
    }

    [Fact]
    public Task UserMoi_Du10Khoa_Bang0TruProfile() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        var u = await UserAsync(c);

        var seq = await new SyncStatsRepository(ctx).GetLatestSeqAsync(u);

        Assert.Equal(E.Order, seq.Keys); // đủ 10 khóa, đúng thứ tự
        Assert.Equal(await LongAsync(c, $"SELECT sync_seq FROM users WHERE user_id = {u}"), seq[E.Profile]);
        Assert.All(E.Order.Skip(1), e => Assert.Equal(0, seq[e]));
    });

    [Theory]
    [MemberData(nameof(Entities))]
    public Task MoiLoai_LayMaxCuaUser(string entity) => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        var u = await UserAsync(c);
        await WriteAsync(c, entity, u);
        var last = await WriteAsync(c, entity, u);

        var seq = await new SyncStatsRepository(ctx).GetLatestSeqAsync(u);

        Assert.Equal(last, seq[entity]);
    });

    [Fact]
    public Task Message_ChiTinhConversationCuaUser() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        var a = await UserAsync(c);
        var b = await UserAsync(c);
        var mine = await WriteAsync(c, E.Message, a);
        await WriteAsync(c, E.Message, b); // seq lớn hơn nhưng thuộc conversation của B

        var seq = await new SyncStatsRepository(ctx).GetLatestSeqAsync(a);

        Assert.Equal(mine, seq[E.Message]);
    });

    [Fact]
    public Task KhongLayDuLieuUserKhac() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        var a = await UserAsync(c);
        var b = await UserAsync(c);
        foreach (var e in E.Order.Skip(1)) await WriteAsync(c, e, b);

        var seq = await new SyncStatsRepository(ctx).GetLatestSeqAsync(a);

        Assert.All(E.Order.Skip(1), e => Assert.Equal(0, seq[e]));
    });

    [Fact]
    public Task TinhCaDongDaXoa() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        var u = await UserAsync(c);
        await WriteAsync(c, E.Conversation, u);
        var id = await ConversationAsync(c, u);
        await ExecAsync(c, $"UPDATE conversations SET is_deleted = true, deleted_at = now() WHERE conversation_id = {id}");
        var deletedSeq = await LongAsync(c, $"SELECT sync_seq FROM conversations WHERE conversation_id = {id}");

        var seq = await new SyncStatsRepository(ctx).GetLatestSeqAsync(u);

        Assert.Equal(deletedSeq, seq[E.Conversation]); // tombstone phải được pull ⇒ tính vào latestSeq
    });
}
