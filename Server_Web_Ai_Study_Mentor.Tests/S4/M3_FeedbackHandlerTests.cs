using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S4;

/// <summary>
/// S4-M3 — <c>FeedbackSyncHandler</c> + repository chung: từng dòng bảng quy tắc S4.3
/// (11 Mục 3.1 D1, 3.5, 3.6, 3.7 D5, 3.8 D7c).
/// </summary>
[Trait("Module", "S4-M3")]
[Trait("Task", "S4-M3-T1")]
public class M3_FeedbackHandlerTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private SyncTestKit Kit => new(fx.Db);
    private const string E = C.SyncEntity.Feedback;

    private static string Now(int addMinutes = 0) => DateTime.UtcNow.AddMinutes(addMinutes).ToString("O");

    private static SyncChangeDto Fb(Guid uid, long rv = 1, string category = C.FeedbackCategory.Bug, string content = "Ứng dụng bị treo") =>
        SyncTestKit.Change(E, uid, rv, new { category, content, createdAt = Now() });

    private async Task<Feedback?> RowAsync(Guid uid)
    {
        await using var ctx = Kit.NewContext();
        return await ctx.Feedback.AsNoTracking().SingleOrDefaultAsync(f => f.Uid == uid);
    }

    private async Task<SyncChangeResultDto> PushOneAsync(long userId, SyncChangeDto change) =>
        Assert.Single((await Kit.PushAsync(userId, change)).Results);

    [Fact]
    public async Task Moi_Applied_StatusNew()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();

        var r = await PushOneAsync(u, Fb(uid));

        Assert.Equal((C.PushStatus.Applied, (string?)null), (r.Status, r.ErrorCode));
        var row = (await RowAsync(uid))!;
        Assert.Equal((u, C.FeedbackCategory.Bug, "Ứng dụng bị treo", C.FeedbackStatus.New, (string?)null, 1L, false),
            (row.UserId, row.Category, row.Content, row.Status, row.AdminNote, row.RowVersion, row.IsDeleted));
        Assert.True(row.SyncSeq > 0);
    }

    [Fact]
    public async Task GuiLai_Ignored_KhongTrung_VaCham()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await PushOneAsync(u, Fb(uid));
        var before = (await RowAsync(uid))!.SyncSeq;

        var r = await PushOneAsync(u, Fb(uid));

        Assert.Equal(C.PushStatus.Ignored, r.Status);
        await using var ctx = Kit.NewContext();
        Assert.Equal(1, await ctx.Feedback.CountAsync(f => f.Uid == uid));
        Assert.True((await RowAsync(uid))!.SyncSeq > before, "IGNORED phải chạm bản ghi (D1) ⇒ sync_seq mới");
    }

    [Fact]
    public async Task UidCuaUserKhac_Forbidden_KhongDoi()
    {
        var (a, _) = await Kit.CreateUserAsync();
        var (b, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await PushOneAsync(a, Fb(uid));
        var before = (await RowAsync(uid))!;

        var update = await PushOneAsync(b, Fb(uid, rv: 9));
        var delete = await PushOneAsync(b, SyncTestKit.Delete(E, uid, 9));

        Assert.All([update, delete], r => Assert.Equal((C.PushStatus.Rejected, C.ErrorCodes.Forbidden), (r.Status, r.ErrorCode)));
        var after = (await RowAsync(uid))!;
        Assert.Equal((before.UserId, before.RowVersion, before.SyncSeq, false), (after.UserId, after.RowVersion, after.SyncSeq, after.IsDeleted));
    }

    [Fact]
    public async Task Xoa_ChuaCo_Ignored_KhongTao()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();

        var r = await PushOneAsync(u, SyncTestKit.Delete(E, uid, 2));

        Assert.Equal(C.PushStatus.Ignored, r.Status);
        Assert.Null(await RowAsync(uid));
    }

    [Fact]
    public async Task Xoa_DaCo_XoaMem_Applied_RowVersionMax()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await PushOneAsync(u, Fb(uid));
        var before = (await RowAsync(uid))!.SyncSeq;

        var r = await PushOneAsync(u, SyncTestKit.Delete(E, uid, 3));

        Assert.Equal(C.PushStatus.Applied, r.Status);
        var row = (await RowAsync(uid))!;
        Assert.True(row.IsDeleted);
        Assert.NotNull(row.DeletedAt);
        Assert.Equal(3, row.RowVersion);
        Assert.True(row.SyncSeq > before);
    }

    [Fact]
    public async Task Xoa_DaXoa_Ignored()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await PushOneAsync(u, Fb(uid));
        await PushOneAsync(u, SyncTestKit.Delete(E, uid, 2));

        var r = await PushOneAsync(u, SyncTestKit.Delete(E, uid, 5));

        Assert.Equal(C.PushStatus.Ignored, r.Status);
        Assert.Equal(2, (await RowAsync(uid))!.RowVersion);
    }

    [Fact]
    public async Task SuaBanDaXoa_Ignored_VaCham_VanXoa()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await PushOneAsync(u, Fb(uid));
        await PushOneAsync(u, SyncTestKit.Delete(E, uid, 2));
        var before = (await RowAsync(uid))!.SyncSeq;

        var r = await PushOneAsync(u, Fb(uid, rv: 5)); // xóa thắng sửa (D5)

        Assert.Equal(C.PushStatus.Ignored, r.Status);
        var row = (await RowAsync(uid))!;
        Assert.True(row.IsDeleted);
        Assert.True(row.SyncSeq > before, "chạm để máy gửi pull về bản đã xóa");
    }

    public static TheoryData<string, object> SaiCases => new()
    {
        { "category lạ", new { category = "khac", content = "x", createdAt = Now() } },
        { "thiếu category", new { content = "x", createdAt = Now() } },
        { "content rỗng", new { category = "bug", content = "", createdAt = Now() } },
        { "content > 2000", new { category = "bug", content = new string('a', 2001), createdAt = Now() } },
        { "content sai kiểu", new { category = "bug", content = 123, createdAt = Now() } },
        { "createdAt tương lai > 5 phút", new { category = "bug", content = "x", createdAt = Now(10) } },
        { "createdAt sai định dạng", new { category = "bug", content = "x", createdAt = "hôm qua" } },
        { "thiếu createdAt", new { category = "bug", content = "x" } },
    };

    [Theory]
    [MemberData(nameof(SaiCases))]
    public async Task Sai_Rejected_Validation_KhongTao(string kind, object data)
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();

        var r = await PushOneAsync(u, SyncTestKit.Change(E, uid, 1, data));
        Assert.True(r.Status == C.PushStatus.Rejected, kind);

        Assert.Equal((C.PushStatus.Rejected, C.ErrorCodes.Validation), (r.Status, r.ErrorCode));
        Assert.Null(await RowAsync(uid));
    }

    [Fact]
    public async Task CreatedAt_LechTrong5Phut_VanNhan()
    {
        var (u, _) = await Kit.CreateUserAsync();

        var r = await PushOneAsync(u, SyncTestKit.Change(E, Guid.NewGuid(), 1,
            new { category = "bug", content = new string('a', 2000), createdAt = Now(3) }));

        Assert.Equal(C.PushStatus.Applied, r.Status);
    }

    [Fact]
    public async Task StatusAdminNote_DoAdmin_KhongNhanTuApp()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();

        await PushOneAsync(u, SyncTestKit.Change(E, uid, 1,
            new { category = "bug", content = "x", createdAt = Now(), status = "resolved", adminNote = "đã sửa" }));

        var row = (await RowAsync(uid))!;
        Assert.Equal((C.FeedbackStatus.New, (string?)null), (row.Status, row.AdminNote));
    }
}
