using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S4;

/// <summary>
/// S4-M4 — <c>ConversationSyncHandler</c> + <c>MessageSyncHandler</c>
/// (kế hoạch S4.3, S4.4 #2–3; 11 Mục 3.1 D1, 3.5, 3.6 D4, 3.7 D5, 3.8 D7b/D7c).
/// </summary>
[Trait("Module", "S4-M4")]
[Trait("Task", "S4-M4-T1")]
public class M4_ConversationMessageTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private SyncTestKit Kit => new(fx.Db);
    private const string Conv = C.SyncEntity.Conversation;
    private const string Msg = C.SyncEntity.Message;

    private static string Now(int addMinutes = 0) => DateTime.UtcNow.AddMinutes(addMinutes).ToString("O");

    private static SyncChangeDto Conversation(Guid uid, long rv = 1, string? title = "Toán lớp 9", string? summary = null, bool isFavorite = false) =>
        SyncTestKit.Change(Conv, uid, rv, new { createdAt = Now(), updatedAt = Now(), title, subject = "math", isFavorite, summary });

    private static SyncChangeDto Message(Guid uid, Guid conversationUid, long rv = 1, string content = "Giải phương trình",
        string sender = "user", string? imageUrl = null, string? requestId = null, bool bookmark = false) =>
        SyncTestKit.Change(Msg, uid, rv, new { conversationUid = conversationUid.ToString(), sender, content, createdAt = Now(), imageUrl, bookmark, requestId });

    private async Task<Conversation?> ConvAsync(Guid uid)
    {
        await using var ctx = Kit.NewContext();
        return await ctx.Conversations.AsNoTracking().SingleOrDefaultAsync(x => x.Uid == uid);
    }

    private async Task<Message?> MsgAsync(Guid uid)
    {
        await using var ctx = Kit.NewContext();
        return await ctx.Messages.AsNoTracking().SingleOrDefaultAsync(x => x.Uid == uid);
    }

    private async Task<string?> SummaryAsync(long conversationId)
    {
        await using var ctx = Kit.NewContext();
        return await ctx.ConversationSummaries.AsNoTracking().Where(s => s.ConversationId == conversationId)
            .Select(s => s.Summary).SingleOrDefaultAsync();
    }

    private async Task<SyncChangeResultDto> PushOneAsync(long userId, SyncChangeDto change) =>
        Assert.Single((await Kit.PushAsync(userId, change)).Results);

    private static void AssertResult(SyncChangeResultDto r, string status, string? errorCode = null) =>
        Assert.Equal((status, errorCode), (r.Status, r.ErrorCode));

    // ── Conversation ──

    [Fact]
    public async Task Conv_Moi_Applied_DuField_CoSummary()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();

        AssertResult(await PushOneAsync(u, Conversation(uid, summary: "Đề bài: x² = 4", isFavorite: true)), C.PushStatus.Applied);

        var row = (await ConvAsync(uid))!;
        Assert.Equal((u, "Toán lớp 9", "math", true, 1L), (row.UserId, row.Title, row.Subject, row.IsFavorite, row.RowVersion));
        Assert.Equal("Đề bài: x² = 4", await SummaryAsync(row.ConversationId));
    }

    [Fact]
    public async Task Conv_ChiFieldBatBuoc_DungMacDinh_KhongSummary()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();

        // J1, J2: app không gửi field null / bằng mặc định
        AssertResult(await PushOneAsync(u, SyncTestKit.Change(Conv, uid, 1, new { createdAt = Now(), updatedAt = Now() })), C.PushStatus.Applied);

        var row = (await ConvAsync(uid))!;
        Assert.Equal(((string?)null, (string?)null, false), (row.Title, row.Subject, row.IsFavorite));
        Assert.Null(await SummaryAsync(row.ConversationId));
    }

    [Fact]
    public async Task Conv_VersionLonHon_CapNhat_UpsertSummary()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await PushOneAsync(u, Conversation(uid, summary: "cũ"));

        AssertResult(await PushOneAsync(u, Conversation(uid, rv: 2, title: "Tên mới", summary: "mới", isFavorite: true)), C.PushStatus.Applied);

        var row = (await ConvAsync(uid))!;
        Assert.Equal(("Tên mới", true, 2L), (row.Title, row.IsFavorite, row.RowVersion));
        Assert.Equal("mới", await SummaryAsync(row.ConversationId));
        await using var ctx = Kit.NewContext();
        Assert.Equal(1, await ctx.ConversationSummaries.CountAsync(s => s.ConversationId == row.ConversationId));
    }

    [Theory]
    [InlineData(2)] // bằng
    [InlineData(1)] // cũ hơn
    public async Task Conv_VersionKhongLonHon_Ignored_VaCham_KhongDoi(long sentVersion)
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await PushOneAsync(u, Conversation(uid, rv: 2, title: "Bản server"));
        var before = (await ConvAsync(uid))!;

        AssertResult(await PushOneAsync(u, Conversation(uid, rv: sentVersion, title: "Bản cũ")), C.PushStatus.Ignored);

        var after = (await ConvAsync(uid))!;
        Assert.Equal(("Bản server", 2L), (after.Title, after.RowVersion));
        Assert.True(after.SyncSeq > before.SyncSeq, "IGNORED phải chạm (D1)");
    }

    [Fact]
    public async Task Conv_UidCuaUserKhac_Forbidden()
    {
        var (a, _) = await Kit.CreateUserAsync();
        var (b, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await PushOneAsync(a, Conversation(uid));

        AssertResult(await PushOneAsync(b, Conversation(uid, rv: 5, title: "Chiếm")), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);
        AssertResult(await PushOneAsync(b, SyncTestKit.Delete(Conv, uid, 5)), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);

        Assert.Equal(("Toán lớp 9", false), ((await ConvAsync(uid))!.Title, (await ConvAsync(uid))!.IsDeleted));
    }

    [Fact]
    public async Task Conv_Xoa_XoaMemMoiMessage_GameGiuNguyen()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        var m1 = Guid.NewGuid();
        var m2 = Guid.NewGuid();
        await Kit.PushAsync(u, Conversation(conv), Message(m1, conv), Message(m2, conv, sender: "ai"));
        var convId = (await ConvAsync(conv))!.ConversationId;
        long gameId;
        await using (var c = await fx.Db.OpenConnectionAsync()) gameId = await GameAsync(c, u, convId);
        var seqBefore = (await MsgAsync(m1))!.SyncSeq;

        AssertResult(await PushOneAsync(u, SyncTestKit.Delete(Conv, conv, 2)), C.PushStatus.Applied);

        var row = (await ConvAsync(conv))!;
        Assert.True(row.IsDeleted && row.DeletedAt != null);
        foreach (var m in new[] { m1, m2 })
        {
            var msg = (await MsgAsync(m))!;
            Assert.True(msg.IsDeleted && msg.DeletedAt != null, "xóa hội thoại ⇒ xóa mềm tin nhắn (D5)");
        }
        Assert.True((await MsgAsync(m1))!.SyncSeq > seqBefore, "tin nhắn bị xóa phải có seq mới để máy khác pull");
        await using var c2 = await fx.Db.OpenConnectionAsync();
        Assert.Equal(0, await LongAsync(c2, $"SELECT count(*) FROM games WHERE game_id = {gameId} AND is_deleted"));
    }

    [Fact]
    public async Task Conv_SuaBanDaXoa_Ignored_VanXoa()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await PushOneAsync(u, Conversation(uid));
        await PushOneAsync(u, SyncTestKit.Delete(Conv, uid, 2));

        AssertResult(await PushOneAsync(u, Conversation(uid, rv: 9, title: "Sửa sau khi xóa")), C.PushStatus.Ignored);

        var row = (await ConvAsync(uid))!;
        Assert.True(row.IsDeleted);
        Assert.Equal("Toán lớp 9", row.Title);
    }

    public static TheoryData<string, object> ConvSai => new()
    {
        { "title > 200", new { createdAt = Now(), updatedAt = Now(), title = new string('a', 201) } },
        { "subject > 50", new { createdAt = Now(), updatedAt = Now(), subject = new string('a', 51) } },
        { "updatedAt tương lai", new { createdAt = Now(), updatedAt = Now(10) } },
        { "thiếu createdAt", new { updatedAt = Now() } },
    };

    [Theory]
    [MemberData(nameof(ConvSai))]
    public async Task Conv_Sai_Rejected_Validation(string kind, object data)
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();

        var r = await PushOneAsync(u, SyncTestKit.Change(Conv, uid, 1, data));

        Assert.True(r.Status == C.PushStatus.Rejected, kind);
        AssertResult(r, C.PushStatus.Rejected, C.ErrorCodes.Validation);
        Assert.Null(await ConvAsync(uid));
    }

    // ── Message ──

    [Fact]
    public async Task Msg_CungLo_SauCha_Applied()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        var msg = Guid.NewGuid();
        var requestId = Guid.NewGuid().ToString();

        var r = (await Kit.PushAsync(u, Conversation(conv), Message(msg, conv, requestId: requestId, bookmark: true))).Results;

        Assert.All(r, x => AssertResult(x, C.PushStatus.Applied));
        var row = (await MsgAsync(msg))!;
        Assert.Equal(((await ConvAsync(conv))!.ConversationId, "user", "Giải phương trình", true, Guid.Parse(requestId)),
            (row.ConversationId, row.Sender, row.Content, row.Bookmark, row.RequestId));
    }

    [Fact]
    public async Task Msg_TruocCha_Retry_GuiLaiDungThuTu_Applied()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        var msg = Guid.NewGuid();

        var first = (await Kit.PushAsync(u, Message(msg, conv), Conversation(conv))).Results;
        AssertResult(first[0], C.PushStatus.Retry, C.ErrorCodes.ParentMissing);
        AssertResult(first[1], C.PushStatus.Applied);
        Assert.Null(await MsgAsync(msg));

        AssertResult(await PushOneAsync(u, Message(msg, conv)), C.PushStatus.Applied);
    }

    [Fact]
    public async Task Msg_ChaCuaUserKhac_Forbidden()
    {
        var (a, _) = await Kit.CreateUserAsync();
        var (b, _) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        await PushOneAsync(a, Conversation(conv));
        var msg = Guid.NewGuid();

        AssertResult(await PushOneAsync(b, Message(msg, conv)), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);
        Assert.Null(await MsgAsync(msg));
    }

    [Fact]
    public async Task Msg_UidCuaUserKhac_Forbidden()
    {
        var (a, _) = await Kit.CreateUserAsync();
        var (b, _) = await Kit.CreateUserAsync();
        var convA = Guid.NewGuid();
        var convB = Guid.NewGuid();
        var msg = Guid.NewGuid();
        await Kit.PushAsync(a, Conversation(convA), Message(msg, convA));
        await PushOneAsync(b, Conversation(convB));

        AssertResult(await PushOneAsync(b, Message(msg, convB, rv: 5, content: "chiếm")), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);
        AssertResult(await PushOneAsync(b, SyncTestKit.Delete(Msg, msg, 5)), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);
        Assert.Equal(("Giải phương trình", false), ((await MsgAsync(msg))!.Content, (await MsgAsync(msg))!.IsDeleted));
    }

    [Fact]
    public async Task Msg_ChaDaXoa_Ignored_KhongTao()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        await PushOneAsync(u, Conversation(conv));
        await PushOneAsync(u, SyncTestKit.Delete(Conv, conv, 2));
        var msg = Guid.NewGuid();

        AssertResult(await PushOneAsync(u, Message(msg, conv)), C.PushStatus.Ignored); // xóa thắng sửa

        Assert.Null(await MsgAsync(msg));
    }

    [Fact]
    public async Task Msg_ImageUrl_DungThuMucCuaUser_Applied()
    {
        var (u, authUid) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        var msg = Guid.NewGuid();

        var r = (await Kit.PushAsync(u, Conversation(conv), Message(msg, conv, imageUrl: $"{authUid}/{msg}.jpg"))).Results;

        AssertResult(r[1], C.PushStatus.Applied);
        Assert.Equal($"{authUid}/{msg}.jpg", (await MsgAsync(msg))!.ImageUrl);
    }

    public static TheoryData<string> MsgSai => ["sender lạ", "content rỗng", "imageUrl thư mục người khác", "imageUrl > 500", "requestId không phải GUID", "conversationUid không phải GUID"];

    [Theory]
    [MemberData(nameof(MsgSai))]
    public async Task Msg_Sai_Rejected_Validation(string kind)
    {
        var (u, authUid) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        await PushOneAsync(u, Conversation(conv));
        var msg = Guid.NewGuid();
        var change = kind switch
        {
            "sender lạ" => Message(msg, conv, sender: "admin"),
            "content rỗng" => Message(msg, conv, content: ""),
            "imageUrl thư mục người khác" => Message(msg, conv, imageUrl: $"{Guid.NewGuid()}/{msg}.jpg"),
            "imageUrl > 500" => Message(msg, conv, imageUrl: $"{authUid}/{new string('a', 500)}.jpg"),
            "requestId không phải GUID" => Message(msg, conv, requestId: "abc"),
            _ => SyncTestKit.Change(Msg, msg, 1, new { conversationUid = "abc", sender = "user", content = "x", createdAt = Now() }),
        };

        var r = await PushOneAsync(u, change);

        Assert.True(r.Status == C.PushStatus.Rejected, kind);
        AssertResult(r, C.PushStatus.Rejected, C.ErrorCodes.Validation);
        Assert.Null(await MsgAsync(msg));
    }

    [Fact]
    public async Task Msg_Sua_ChiContentImageBookmark()
    {
        var (u, authUid) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        var other = Guid.NewGuid();
        var msg = Guid.NewGuid();
        await Kit.PushAsync(u, Conversation(conv), Conversation(other), Message(msg, conv));

        // Đổi cả conversationUid + sender: không được đổi; content / imageUrl / bookmark: đổi
        AssertResult(await PushOneAsync(u, Message(msg, other, rv: 2, content: "Đã sửa", sender: "ai",
            imageUrl: $"{authUid}/a.png", bookmark: true)), C.PushStatus.Applied);

        var row = (await MsgAsync(msg))!;
        Assert.Equal(((await ConvAsync(conv))!.ConversationId, "user", "Đã sửa", $"{authUid}/a.png", true, 2L),
            (row.ConversationId, row.Sender, row.Content, row.ImageUrl, row.Bookmark, row.RowVersion));
    }

    [Fact]
    public async Task Msg_VersionKhongLonHon_Ignored_VaCham()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        var msg = Guid.NewGuid();
        await Kit.PushAsync(u, Conversation(conv), Message(msg, conv, rv: 2));
        var before = (await MsgAsync(msg))!.SyncSeq;

        AssertResult(await PushOneAsync(u, Message(msg, conv, rv: 2, content: "khác")), C.PushStatus.Ignored);

        var row = (await MsgAsync(msg))!;
        Assert.Equal("Giải phương trình", row.Content);
        Assert.True(row.SyncSeq > before);
    }

    [Fact]
    public async Task Msg_RequestIdTrungTrongHoiThoai_Rejected()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        var requestId = Guid.NewGuid().ToString();
        await Kit.PushAsync(u, Conversation(conv), Message(Guid.NewGuid(), conv, requestId: requestId));
        var dup = Guid.NewGuid();

        AssertResult(await PushOneAsync(u, Message(dup, conv, requestId: requestId)), C.PushStatus.Rejected, C.ErrorCodes.Validation);
        Assert.Null(await MsgAsync(dup));
    }

    [Fact]
    public async Task Msg_Xoa_ChuaCo_Ignored_DaCo_Applied()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        var msg = Guid.NewGuid();
        await Kit.PushAsync(u, Conversation(conv), Message(msg, conv));

        AssertResult(await PushOneAsync(u, SyncTestKit.Delete(Msg, Guid.NewGuid(), 2)), C.PushStatus.Ignored);
        AssertResult(await PushOneAsync(u, SyncTestKit.Delete(Msg, msg, 2)), C.PushStatus.Applied);
        AssertResult(await PushOneAsync(u, SyncTestKit.Delete(Msg, msg, 3)), C.PushStatus.Ignored);

        var row = (await MsgAsync(msg))!;
        Assert.Equal((true, 2L), (row.IsDeleted, row.RowVersion));
    }
}
