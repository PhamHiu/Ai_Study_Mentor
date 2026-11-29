using Server_Web_Ai_Study_Mentor.DTOs.Ai;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.AI;

/// <summary>
/// SA-M4 — <c>AiProxyService</c>: kiểm request ⇒ quota ⇒ chọn vị trí ⇒ gọi ⇒ dự phòng ⇒ khóa tạm ⇒ ghi log
/// (mytask/plan/AI_proxy_chitiet.md). DB seed thật (vị trí AI, giá, trigger sync_seq) + client AI giả.
/// </summary>
[Trait("Module", "SA-M4")]
public class M4_AiProxyServiceTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private const string Primary = "deepseek-v4.1-flash";
    private const string Fallback = "vgpt/gpt-6.1-sol";

    private async Task<(AiProxyTestKit Kit, long User)> SetupAsync()
    {
        var kit = new AiProxyTestKit(fx.Db);
        await kit.SetKeysAsync();
        return (kit, await kit.NewUserAsync());
    }

    private static async Task AssertAppErrorAsync(int status, string code, Func<Task> act)
    {
        var e = await Assert.ThrowsAsync<AppException>(act);
        Assert.Equal((status, code), (e.StatusCode, e.ErrorCode));
    }

    private static DateTime VietnamTodayStartUtc()
    {
        var vn = DateTime.UtcNow + VietnamTime.Offset;
        return DateTime.SpecifyKind(vn.Date - VietnamTime.Offset, DateTimeKind.Utc);
    }

    // ── T1 kiểm request ──

    public static TheoryData<AiChatRequestDto> RequestSai => new()
    {
        new AiChatRequestDto("la", "x"),
        new AiChatRequestDto(C.AiFeature.ImageGen, "x"),
        new AiChatRequestDto("chat", "   "),
        new AiChatRequestDto("chat", "x", AttachmentMimeType: "application/pdf", AttachmentBase64: "QUJD"),
        new AiChatRequestDto("chat", "x", AttachmentMimeType: "image/png", AttachmentBase64: "khong-phai-base64!!"),
        new AiChatRequestDto("chat", "x", AttachmentMimeType: "image/png"),
        new AiChatRequestDto("chat", "x", GroupUid: "khong-phai-uuid"),
    };

    [Theory]
    [Trait("Task", "SA-M4-T1")]
    [MemberData(nameof(RequestSai))]
    public async Task RequestSai_400_KhongGoiAi(AiChatRequestDto request)
    {
        var (kit, u) = await SetupAsync();

        await AssertAppErrorAsync(400, C.ErrorCodes.Validation, () => kit.ChatAsync(u, request));

        Assert.Empty(kit.Client.Calls);
        Assert.Empty(await kit.LogsAsync(u));
    }

    // ── T2 quota ──

    [Fact]
    [Trait("Task", "SA-M4-T2")]
    public async Task Quota_Du30SuccessChat_429()
    {
        var (kit, u) = await SetupAsync();
        await kit.AddLogsAsync(u, 20, C.AiFeature.Chat, "success", DateTime.UtcNow);
        await kit.AddLogsAsync(u, 10, C.AiFeature.Enhance, "success", DateTime.UtcNow);

        await AssertAppErrorAsync(429, C.ErrorCodes.QuotaExceeded, () => kit.ChatAsync(u, AiProxyTestKit.Chat()));
        // practice kiểm theo hạn mức chat (giữ hành vi app)
        await AssertAppErrorAsync(429, C.ErrorCodes.QuotaExceeded, () => kit.ChatAsync(u, AiProxyTestKit.Chat(C.AiFeature.Practice)));
        Assert.Empty(kit.Client.Calls);
    }

    [Fact]
    [Trait("Task", "SA-M4-T2")]
    public async Task Quota_KhongTinhError_HomQua_NguoiKhac()
    {
        var (kit, u) = await SetupAsync();
        var other = await kit.NewUserAsync();
        await kit.AddLogsAsync(u, 29, C.AiFeature.Chat, "success", DateTime.UtcNow);
        await kit.AddLogsAsync(u, 5, C.AiFeature.Chat, "error", DateTime.UtcNow);
        await kit.AddLogsAsync(u, 5, C.AiFeature.Chat, "success", VietnamTodayStartUtc().AddMinutes(-1));
        await kit.AddLogsAsync(other, 30, C.AiFeature.Chat, "success", DateTime.UtcNow);
        kit.Client.Ok("2");

        var w = await kit.ChatAsync(u, AiProxyTestKit.Chat());

        Assert.NotNull(w.Done);
    }

    [Fact]
    [Trait("Task", "SA-M4-T2")]
    public async Task Quota_GameDemRieng_TheoGamePerDay()
    {
        var (kit, u) = await SetupAsync();
        await kit.AddLogsAsync(u, 30, C.AiFeature.Chat, "success", DateTime.UtcNow);   // chat hết lượt
        await kit.AddLogsAsync(u, 9, C.AiFeature.Practice, "success", DateTime.UtcNow);
        kit.Client.Ok("[]");

        Assert.NotNull((await kit.ChatAsync(u, AiProxyTestKit.Chat(C.AiFeature.Game))).Done);   // game: 9/10 ⇒ còn

        await AssertAppErrorAsync(429, C.ErrorCodes.QuotaExceeded, () => kit.ChatAsync(u, AiProxyTestKit.Chat(C.AiFeature.Game)));
    }

    [Fact]
    [Trait("Task", "SA-M4-T2")]
    public async Task Assist_HetLuotChatVanGoiDuoc_KhongTinhLuot()
    {
        var (kit, u) = await SetupAsync();
        await kit.AddLogsAsync(u, 29, C.AiFeature.Chat, "success", DateTime.UtcNow);
        kit.Client.Ok("Tên chủ đề").Ok("Đáp");

        Assert.NotNull((await kit.ChatAsync(u, AiProxyTestKit.Chat(C.AiFeature.Assist))).Done);
        Assert.NotNull((await kit.ChatAsync(u, AiProxyTestKit.Chat())).Done);   // vẫn còn lượt chat thứ 30

        await kit.AddLogsAsync(u, 5, C.AiFeature.Chat, "success", DateTime.UtcNow);
        kit.Client.Ok("Tên 2");
        Assert.NotNull((await kit.ChatAsync(u, AiProxyTestKit.Chat(C.AiFeature.Assist))).Done);   // hết lượt chat vẫn gọi được
        Assert.Equal(2, (await kit.LogsAsync(u)).Count(l => l.Feature == C.AiFeature.Assist));
    }

    // ── T3 primary OK ──

    [Fact]
    [Trait("Task", "SA-M4-T3")]
    public async Task PrimaryOk_ChuyenDelta_Done_1LogSuccess()
    {
        var (kit, u) = await SetupAsync();
        kit.Client.Ok("Đáp án 2", input: 1000, output: 500, "Đáp ", "án 2");

        var w = await kit.ChatAsync(u, AiProxyTestKit.Chat() with { MaxOutputTokens = 99999 });

        Assert.Equal(["delta", "delta", "done"], w.Events);
        Assert.Equal(["Đáp ", "án 2"], w.Deltas);
        var call = Assert.Single(kit.Client.Calls);
        Assert.Equal((Primary, "k-primary"), (call.Model, call.ApiKey));   // khóa đã giải mã
        Assert.Equal(4096, call.Call!.MaxTokens);                          // kẹp trần
        Assert.Equal("Bạn là gia sư", call.Call.SystemPrompt);

        var log = Assert.Single(await kit.LogsAsync(u));
        Assert.Equal(("chat", "deepseek", Primary, "success", 1000, 500), (log.Feature, log.Provider, log.Model, log.Status, log.InputTokens, log.OutputTokens));
        Assert.NotNull(log.ModelId);
        Assert.Equal(0.0015m, log.CostUsd);   // 1000×0.5/1e6 + 500×2/1e6
        Assert.True(log.SyncSeq > 0);          // trigger cấp ⇒ app pull được

        Assert.Equal("Đáp án 2", w.Done!.Text);
        Assert.Equal(log.Uid.ToString(), w.Done.UsageUid);
        Assert.Equal(("chat", "deepseek", Primary, "success", 1000, 500), (w.Done.Usage.Feature, w.Done.Usage.Provider, w.Done.Usage.Model, w.Done.Usage.Status, w.Done.Usage.InputTokens, w.Done.Usage.OutputTokens));
    }

    [Fact]
    [Trait("Task", "SA-M4-T3")]
    public async Task MaxTokens_MacDinh2048()
    {
        var (kit, u) = await SetupAsync();
        kit.Client.Ok("x");

        await kit.ChatAsync(u, AiProxyTestKit.Chat());

        Assert.Equal(2048, kit.Client.Calls.First().Call!.MaxTokens);
    }

    // ── T4 dự phòng ──

    [Fact]
    [Trait("Task", "SA-M4-T4")]
    public async Task PrimaryLoiGiuaChung_Restart_FallbackOk_2Log()
    {
        var (kit, u) = await SetupAsync();
        kit.Client.Fail(null, "timeout 20s", "chữ dở").Ok("Đúng", 5, 6);

        var w = await kit.ChatAsync(u, AiProxyTestKit.Chat());

        Assert.Equal(["delta", "restart", "delta", "done"], w.Events);
        Assert.Equal([Primary, Fallback], kit.Client.Calls.Select(c => c.Model));
        Assert.Equal("k-fallback", kit.Client.Calls.ElementAt(1).ApiKey);
        var logs = await kit.LogsAsync(u);
        Assert.Equal([("deepseek", "error"), ("vilao", "success")], logs.Select(l => (l.Provider, l.Status)));
        Assert.Equal("timeout 20s", logs[0].ErrorMessage);
        Assert.Equal("vilao", w.Done!.Usage.Provider);
    }

    [Fact]
    [Trait("Task", "SA-M4-T4")]
    public async Task PrimaryLoiTruocKhiCoChu_KhongRestart()
    {
        var (kit, u) = await SetupAsync();
        kit.Client.Fail(500).Ok("Đúng");

        var w = await kit.ChatAsync(u, AiProxyTestKit.Chat());

        Assert.Equal(["delta", "done"], w.Events);
    }

    // ── T5 cả 2 lỗi ──

    [Fact]
    [Trait("Task", "SA-M4-T5")]
    public async Task Ca2Loi_ErrorAiUnavailable_2LogError()
    {
        var (kit, u) = await SetupAsync();
        kit.Client.Fail(500).Fail(null, "mất mạng");

        var w = await kit.ChatAsync(u, AiProxyTestKit.Chat());

        Assert.Equal(["error"], w.Events);
        Assert.Equal(C.ErrorCodes.AiUnavailable, w.Error!.Value.Code);
        Assert.Equal(["error", "error"], (await kit.LogsAsync(u)).Select(l => l.Status));
    }

    [Fact]
    [Trait("Task", "SA-M4-T5")]
    public async Task CoLoi402_ErrorPaymentRequired()
    {
        var (kit, u) = await SetupAsync();
        kit.Client.Fail(402, "HTTP 402: het tien").Fail(500);

        var w = await kit.ChatAsync(u, AiProxyTestKit.Chat());

        Assert.Equal(C.ErrorCodes.PaymentRequired, w.Error!.Value.Code);
    }

    // ── T6 khóa tạm ──

    [Theory]
    [Trait("Task", "SA-M4-T6")]
    [InlineData(429, 10 * 60)]
    [InlineData(402, 6 * 60 * 60)]
    [InlineData(503, 60)]
    public async Task LoiHanMuc_KhoaPrimary_DenHan_GoiLai(int status, int blockSeconds)
    {
        var (kit, u) = await SetupAsync();
        kit.Client.Fail(status).Ok("a").Ok("b").Ok("c");

        await kit.ChatAsync(u, AiProxyTestKit.Chat());      // primary lỗi ⇒ khóa ⇒ fallback
        kit.Clock.Now += TimeSpan.FromSeconds(blockSeconds - 1);
        await kit.ChatAsync(u, AiProxyTestKit.Chat());      // còn khóa ⇒ thẳng fallback, không log primary
        kit.Clock.Now += TimeSpan.FromSeconds(2);
        await kit.ChatAsync(u, AiProxyTestKit.Chat());      // hết khóa ⇒ primary

        Assert.Equal([Primary, Fallback, Fallback, Primary], kit.Client.Calls.Select(c => c.Model));
        Assert.Equal(4, (await kit.LogsAsync(u)).Count);   // 1 error + 3 success
    }

    [Fact]
    [Trait("Task", "SA-M4-T6")]
    public async Task BoQuaVi402_VanBaoPaymentRequired()
    {
        // Chạy thật 29/11: lượt 1 fallback 402 ⇒ khóa 6 giờ; lượt 2 bỏ qua fallback nhưng vẫn phải báo hết tiền, không phải "gián đoạn"
        var (kit, u) = await SetupAsync();
        kit.Client.Fail(402, "HTTP 402: het tien");

        await kit.ChatAsync(u, AiProxyTestKit.Chat() with { PreferFallback = true });
        var w = await kit.ChatAsync(u, AiProxyTestKit.Chat() with { PreferFallback = true });

        Assert.Single(kit.Client.Calls);
        Assert.Equal(C.ErrorCodes.PaymentRequired, w.Error!.Value.Code);
    }

    [Fact]
    [Trait("Task", "SA-M4-T6")]
    public async Task Loi500_KhongKhoa()
    {
        var (kit, u) = await SetupAsync();
        kit.Client.Fail(500).Ok("a").Ok("b");

        await kit.ChatAsync(u, AiProxyTestKit.Chat());
        await kit.ChatAsync(u, AiProxyTestKit.Chat());

        Assert.Equal([Primary, Fallback, Primary], kit.Client.Calls.Select(c => c.Model));
    }

    [Fact]
    [Trait("Task", "SA-M4-T6")]
    public async Task CaHaiDangKhoa_ErrorAiUnavailable_KhongGoi()
    {
        var (kit, u) = await SetupAsync();
        kit.Client.Fail(429).Fail(429);
        await kit.ChatAsync(u, AiProxyTestKit.Chat());

        var w = await kit.ChatAsync(u, AiProxyTestKit.Chat());

        Assert.Equal(2, kit.Client.Calls.Count);
        Assert.Equal(C.ErrorCodes.AiUnavailable, w.Error!.Value.Code);
    }

    // ── T7 preferFallback ──

    [Fact]
    [Trait("Task", "SA-M4-T7")]
    public async Task PreferFallback_ChiGoiFallback()
    {
        var (kit, u) = await SetupAsync();
        kit.Client.Ok("x");

        await kit.ChatAsync(u, AiProxyTestKit.Chat() with { PreferFallback = true });

        Assert.Equal([Fallback], kit.Client.Calls.Select(c => c.Model));
    }

    // ── T8 khóa ──

    [Fact]
    [Trait("Task", "SA-M4-T8")]
    public async Task ThieuKhoaPrimary_GoiThangFallback()
    {
        var kit = new AiProxyTestKit(fx.Db);
        await kit.SetKeysAsync(primary: false);
        var u = await kit.NewUserAsync();
        kit.Client.Ok("x");

        await kit.ChatAsync(u, AiProxyTestKit.Chat());

        Assert.Equal([Fallback], kit.Client.Calls.Select(c => c.Model));
        await kit.SetKeysAsync();
    }

    [Fact]
    [Trait("Task", "SA-M4-T8")]
    public async Task KhongCoKhoaNao_503TruocKhiStream()
    {
        var kit = new AiProxyTestKit(fx.Db);
        await kit.SetKeysAsync(primary: false, fallback: false);
        var u = await kit.NewUserAsync();
        try
        {
            await AssertAppErrorAsync(503, C.ErrorCodes.AiUnavailable, () => kit.ChatAsync(u, AiProxyTestKit.Chat()));
            Assert.Empty(kit.Client.Calls);
        }
        finally { await kit.SetKeysAsync(); }
    }

    // ── T9 nhóm lô ──

    [Fact]
    [Trait("Task", "SA-M4-T9")]
    public async Task GroupUid_NhieuLo_1DongLog_CongToken_Quota1()
    {
        var (kit, u) = await SetupAsync();
        await kit.AddLogsAsync(u, 9, C.AiFeature.Game, "success", DateTime.UtcNow);   // còn 1 lượt game
        var group = Guid.NewGuid().ToString();
        kit.Client.Ok("[1]", 100, 10).Ok("[2]", 200, 20).Ok("[3]", 300, 30);
        var req = AiProxyTestKit.Chat(C.AiFeature.Game) with { GroupUid = group };

        var w1 = await kit.ChatAsync(u, req);
        var w2 = await kit.ChatAsync(u, req);   // lô sau cùng nhóm ⇒ không bị chặn dù đã đủ 10
        var w3 = await kit.ChatAsync(u, req);

        var groupLogs = (await kit.LogsAsync(u)).Where(l => l.Uid.ToString() == group).ToList();
        var log = Assert.Single(groupLogs);
        Assert.Equal((600, 60), (log.InputTokens, log.OutputTokens));
        Assert.Equal([group, group, group], new[] { w1, w2, w3 }.Select(w => w.Done!.UsageUid));
        Assert.Equal((600, 60), (w3.Done!.Usage.InputTokens, w3.Done.Usage.OutputTokens));

        // nhóm khác ⇒ đã 10/10
        await AssertAppErrorAsync(429, C.ErrorCodes.QuotaExceeded, () => kit.ChatAsync(u, req with { GroupUid = Guid.NewGuid().ToString() }));
    }

    [Fact]
    [Trait("Task", "SA-M4-T9")]
    public async Task GroupUid_6LoSongSong_1DongLog_DuToken()
    {
        var (kit, u) = await SetupAsync();
        var group = Guid.NewGuid().ToString();
        for (var i = 0; i < 6; i++) kit.Client.Ok("[x]", 100, 10);
        var req = AiProxyTestKit.Chat(C.AiFeature.Game) with { GroupUid = group };

        var all = await Task.WhenAll(Enumerable.Range(0, 6).Select(_ => kit.ChatAsync(u, req)));

        var log = Assert.Single(await kit.LogsAsync(u));
        Assert.Equal((group, 600, 60), (log.Uid.ToString(), log.InputTokens, log.OutputTokens));
        Assert.All(all, w => Assert.Equal(group, w.Done!.UsageUid));
    }

    [Fact]
    [Trait("Task", "SA-M4-T9")]
    public async Task GroupUid_TrungUidCuaNguoiKhac_KhongDung()
    {
        var (kit, u) = await SetupAsync();
        var other = await kit.NewUserAsync();
        var group = Guid.NewGuid().ToString();
        kit.Client.Ok("a").Ok("b");
        await kit.ChatAsync(other, AiProxyTestKit.Chat() with { GroupUid = group });

        var w = await kit.ChatAsync(u, AiProxyTestKit.Chat() with { GroupUid = group });

        Assert.NotEqual(group, w.Done!.UsageUid);
        Assert.Single(await kit.LogsAsync(u));
        Assert.Equal(20, Assert.Single(await kit.LogsAsync(other)).OutputTokens);   // log người kia không đổi
    }

    // ── T10 ảnh ──

    [Fact]
    [Trait("Task", "SA-M4-T10")]
    public async Task Anh_GoiViTriImage_LogImageGen_KhongTinhQuota()
    {
        var (kit, u) = await SetupAsync();
        await kit.AddLogsAsync(u, 30, C.AiFeature.Chat, "success", DateTime.UtcNow);
        kit.Client.Ok("https://img.test/a.png");

        var r = await kit.RunAsync(s => s.ImageAsync(u, new AiImageRequestDto("con mèo"), CancellationToken.None));

        Assert.Equal("https://img.test/a.png", r.Url);
        var call = Assert.Single(kit.Client.Calls);
        Assert.Equal(("bh5/gemini-3.1-flash-lite-image", "k-image-ban-ro", "con mèo"), (call.Model, call.ApiKey, call.Prompt));
        var log = (await kit.LogsAsync(u)).Single(l => l.Feature == C.AiFeature.ImageGen);
        Assert.Equal(("vilao", "success"), (log.Provider, log.Status));
        Assert.Equal(log.Uid.ToString(), r.UsageUid);
    }

    [Fact]
    [Trait("Task", "SA-M4-T10")]
    public async Task Anh_Loi_503_CoLogError()
    {
        var (kit, u) = await SetupAsync();
        kit.Client.Fail(500);

        await AssertAppErrorAsync(503, C.ErrorCodes.AiUnavailable,
            () => kit.RunAsync(s => s.ImageAsync(u, new AiImageRequestDto("x"), CancellationToken.None)));
        Assert.Equal("error", Assert.Single(await kit.LogsAsync(u)).Status);
    }

    [Fact]
    [Trait("Task", "SA-M4-T10")]
    public async Task Anh_PromptRong_400()
    {
        var (kit, u) = await SetupAsync();

        await AssertAppErrorAsync(400, C.ErrorCodes.Validation,
            () => kit.RunAsync(s => s.ImageAsync(u, new AiImageRequestDto("  "), CancellationToken.None)));
    }
}
