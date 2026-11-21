using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S4;

/// <summary>
/// S4-M6 — <c>XpSyncHandler</c> (+ <c>users.total_xp</c>) + <c>AiUsageSyncHandler</c> (+ <c>model_id</c>, <c>cost_usd</c>)
/// (kế hoạch S4.4 #6–7; 11 Mục 2.6, 3.6, 3.8 D7c).
/// </summary>
[Trait("Module", "S4-M6")]
[Trait("Task", "S4-M6-T1")]
public class M6_XpAiUsageTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private SyncTestKit Kit => new(fx.Db);
    private const string X = C.SyncEntity.Xp;
    private const string U = C.SyncEntity.AiUsage;

    private static string Now(int addMinutes = 0) => DateTime.UtcNow.AddMinutes(addMinutes).ToString("O");

    private static SyncChangeDto Xp(Guid uid, int amount = 20, string sourceType = C.XpSourceType.Quiz, string? sourceRefUid = null) =>
        SyncTestKit.Change(X, uid, 1, new { sourceType, sourceRefUid = sourceRefUid ?? Guid.NewGuid().ToString(), xpAmount = amount, createdAt = Now() });

    private static SyncChangeDto Usage(Guid uid, string provider = "deepseek", string model = "deepseek-v4.1-flash",
        int inputTokens = 1000, int outputTokens = 500, string status = "success", string feature = C.AiFeature.Chat) =>
        SyncTestKit.Change(U, uid, 1, new { feature, provider, model, status, createdAt = Now(), inputTokens, outputTokens });

    private async Task<SyncChangeResultDto> PushOneAsync(long userId, SyncChangeDto change) =>
        Assert.Single((await Kit.PushAsync(userId, change)).Results);

    private static void AssertResult(SyncChangeResultDto r, string status, string? errorCode = null) =>
        Assert.Equal((status, errorCode), (r.Status, r.ErrorCode));

    private async Task<long> TotalXpAsync(long userId)
    {
        await using var ctx = Kit.NewContext();
        return await ctx.Users.Where(u => u.UserId == userId).Select(u => u.TotalXp).SingleAsync();
    }

    private async Task<AiUsageLog?> UsageAsync(Guid uid)
    {
        await using var ctx = Kit.NewContext();
        return await ctx.AiUsageLogs.AsNoTracking().SingleOrDefaultAsync(x => x.Uid == uid);
    }

    // ── XP ──

    [Fact]
    public async Task Xp_Them_CapNhatTotalXp_KhongTinhDongDaXoa()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var a = Guid.NewGuid();
        var refUid = Guid.NewGuid().ToString();

        var r = (await Kit.PushAsync(u, Xp(a, 20, sourceRefUid: refUid), Xp(Guid.NewGuid(), 5, C.XpSourceType.Chat))).Results;

        Assert.All(r, x => AssertResult(x, C.PushStatus.Applied));
        Assert.Equal(25, await TotalXpAsync(u));
        await using (var ctx = Kit.NewContext())
        {
            var row = await ctx.XpLedger.SingleAsync(x => x.Uid == a);
            Assert.Equal((u, C.XpSourceType.Quiz, Guid.Parse(refUid), 20), (row.UserId, row.SourceType, row.SourceRefUid, row.XpAmount));
        }

        AssertResult(await PushOneAsync(u, SyncTestKit.Delete(X, a, 2)), C.PushStatus.Applied);
        Assert.Equal(5, await TotalXpAsync(u)); // dòng đã xóa không tính
    }

    [Fact]
    public async Task Xp_DaCo_Ignored_KhongCongLai()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await PushOneAsync(u, Xp(uid, 20));

        AssertResult(await PushOneAsync(u, Xp(uid, 20)), C.PushStatus.Ignored);

        Assert.Equal(20, await TotalXpAsync(u));
    }

    [Fact]
    public async Task Xp_Practice_100_DuocNhan_TheoMaxQuestions()
    {
        var (u, _) = await Kit.CreateUserAsync();

        // PRACTICE = 5 × số câu đúng; game.max_questions = 20 ⇒ tối đa 100 (> max(xp.stage_reward) = 60)
        AssertResult(await PushOneAsync(u, Xp(Guid.NewGuid(), 100, C.XpSourceType.Practice)), C.PushStatus.Applied);
        AssertResult(await PushOneAsync(u, Xp(Guid.NewGuid(), 101, C.XpSourceType.Practice)), C.PushStatus.Rejected, C.ErrorCodes.Validation);
    }

    [Fact]
    public async Task Xp_GioiHan_DocTuAppSettings()
    {
        var (u, _) = await Kit.CreateUserAsync();
        await using (var c = await fx.Db.OpenConnectionAsync())
            await ExecAsync(c, "UPDATE app_settings SET setting_value = '[20, 40, 60, 150]' WHERE setting_key = 'xp.stage_reward'");
        try
        {
            AssertResult(await PushOneAsync(u, Xp(Guid.NewGuid(), 150)), C.PushStatus.Applied);
        }
        finally
        {
            await using var c = await fx.Db.OpenConnectionAsync();
            await ExecAsync(c, "UPDATE app_settings SET setting_value = '[20, 40, 60, 50]' WHERE setting_key = 'xp.stage_reward'");
        }
    }

    public static TheoryData<string> XpSai => ["sourceType lạ", "xpAmount 0", "xpAmount âm", "xpAmount quá lớn", "sourceRefUid không phải GUID", "createdAt tương lai"];

    [Theory]
    [MemberData(nameof(XpSai))]
    public async Task Xp_Sai_Rejected_Validation(string kind)
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        var change = kind switch
        {
            "sourceType lạ" => Xp(uid, sourceType: "bonus"),
            "xpAmount 0" => Xp(uid, 0),
            "xpAmount âm" => Xp(uid, -5),
            "xpAmount quá lớn" => Xp(uid, 1000),
            "sourceRefUid không phải GUID" => Xp(uid, sourceRefUid: "abc"),
            _ => SyncTestKit.Change(X, uid, 1, new { sourceType = "quiz", sourceRefUid = Guid.NewGuid().ToString(), xpAmount = 20, createdAt = Now(10) }),
        };

        var r = await PushOneAsync(u, change);

        Assert.True(r.Status == C.PushStatus.Rejected, kind);
        AssertResult(r, C.PushStatus.Rejected, C.ErrorCodes.Validation);
        Assert.Equal(0, await TotalXpAsync(u));
    }

    [Fact]
    public async Task Xp_UidNguoiKhac_Forbidden()
    {
        var (a, _) = await Kit.CreateUserAsync();
        var (b, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await PushOneAsync(a, Xp(uid));

        AssertResult(await PushOneAsync(b, Xp(uid)), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);
        Assert.Equal(0, await TotalXpAsync(b));
    }

    // ── AI usage ──

    [Fact]
    public async Task AiUsage_CoModel_GanModelId_TinhCost()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var provider = $"p{Guid.NewGuid():N}"[..20];
        long modelId;
        await using (var c = await fx.Db.OpenConnectionAsync())
            modelId = await LongAsync(c, "INSERT INTO ai_models (provider, model, base_url, api_key, input_price_per_1m, output_price_per_1m) " +
                                         $"VALUES ('{provider}', 'm-1', 'https://x/v1', '', 0.5, 2) RETURNING model_id");
        var uid = Guid.NewGuid();

        AssertResult(await PushOneAsync(u, Usage(uid, provider, "m-1", inputTokens: 1000, outputTokens: 500)), C.PushStatus.Applied);

        var row = (await UsageAsync(uid))!;
        Assert.Equal((u, (long?)modelId, 1000, 500, "success"), (row.UserId, row.ModelId, row.InputTokens, row.OutputTokens, row.Status));
        Assert.Equal(0.0015m, row.CostUsd); // 1000 × 0.5 / 10⁶ + 500 × 2 / 10⁶
    }

    [Fact]
    public async Task AiUsage_KhongCoModel_Null_Cost0_VanApplied()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();

        AssertResult(await PushOneAsync(u, Usage(uid, "khong-co", "model-la")), C.PushStatus.Applied);

        var row = (await UsageAsync(uid))!;
        Assert.Equal(((long?)null, 0m), (row.ModelId, row.CostUsd));
    }

    [Fact]
    public async Task AiUsage_MacDinhToken0_LoiCoErrorMessage()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();

        // J1: app không gửi inputTokens / outputTokens = 0
        AssertResult(await PushOneAsync(u, SyncTestKit.Change(U, uid, 1,
            new { feature = C.AiFeature.Game, provider = "vilao", model = "x", status = "error", createdAt = Now(), errorMessage = "429" })), C.PushStatus.Applied);

        var row = (await UsageAsync(uid))!;
        Assert.Equal((0, 0, "error", "429"), (row.InputTokens, row.OutputTokens, row.Status, row.ErrorMessage));
    }

    [Fact]
    public async Task AiUsage_DaCo_Ignored()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await PushOneAsync(u, Usage(uid));

        AssertResult(await PushOneAsync(u, Usage(uid, inputTokens: 9)), C.PushStatus.Ignored);
        Assert.Equal(1000, (await UsageAsync(uid))!.InputTokens);
    }

    public static TheoryData<string> UsageSai => ["feature lạ", "status lạ", "token âm", "provider > 20", "model > 60", "provider rỗng"];

    [Theory]
    [MemberData(nameof(UsageSai))]
    public async Task AiUsage_Sai_Rejected_Validation(string kind)
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        var change = kind switch
        {
            "feature lạ" => Usage(uid, feature: "translate"),
            "status lạ" => Usage(uid, status: "ok"),
            "token âm" => Usage(uid, inputTokens: -1),
            "provider > 20" => Usage(uid, provider: new string('p', 21)),
            "model > 60" => Usage(uid, model: new string('m', 61)),
            _ => Usage(uid, provider: ""),
        };

        var r = await PushOneAsync(u, change);

        Assert.True(r.Status == C.PushStatus.Rejected, kind);
        AssertResult(r, C.PushStatus.Rejected, C.ErrorCodes.Validation);
        Assert.Null(await UsageAsync(uid));
    }
}
