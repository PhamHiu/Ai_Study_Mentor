using System.Text.Json;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Logging.Abstractions;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Repositories;
using Server_Web_Ai_Study_Mentor.Services.Sync;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S4;

/// <summary>S4-M2 — khung <c>SyncService.PushAsync</c> (kế hoạch S4.2; 11 Mục 2.4, 2.6) — handler giả.</summary>
[Trait("Module", "S4-M2")]
[Trait("Task", "S4-M2-T1")]
public class M2_SyncServiceTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private SyncTestKit Kit => new(fx.Db);

    /// <summary>Handler giả: hành vi theo <c>data.act</c> — <c>ok</c> / <c>ignore</c> / <c>forbid</c> / <c>parent</c> / <c>crash</c>.</summary>
    private sealed class FakeHandler(string entity, MentorDbContext db, IUnitOfWork uow, List<string> calls) : ISyncHandler
    {
        public string Entity => entity;

        public async Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct = default)
        {
            calls.Add(change.Uid);
            var act = change.Data.TryGetProperty("act", out var a) ? a.GetString() : "ok";
            var key = change.Data.TryGetProperty("key", out var k) ? k.GetString() : null;
            if (key != null) db.AppSettings.Add(new AppSetting { SettingKey = key, SettingValue = "1", UpdatedAt = DateTime.UtcNow });
            switch (act)
            {
                case "forbid": throw new AppException(403, C.ErrorCodes.Forbidden, "không phải của bạn");
                case "parent": throw new AppException(409, C.ErrorCodes.ParentMissing, "chưa có cha");
                case "crash": throw new InvalidOperationException("lỗi không lường trước");
            }
            await uow.SaveChangesAsync(ct);
            return new SyncChangeResultDto(entity, change.Uid, act == "ignore" ? C.PushStatus.Ignored : C.PushStatus.Applied);
        }

        public Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct = default) => throw new NotSupportedException();
    }

    private sealed record Run(SyncService Service, List<string> Calls, MentorDbContext Db);

    private Run NewRun()
    {
        var db = Kit.NewContext();
        var uow = new UnitOfWork(db);
        var calls = new List<string>();
        var handlers = new[] { C.SyncEntity.Conversation, C.SyncEntity.Feedback }.Select(e => new FakeHandler(e, db, uow, calls));
        return new Run(new SyncService(handlers, uow, new SyncLogRepository(db), NullLogger<SyncService>.Instance), calls, db);
    }

    private static SyncChangeDto Item(string act = "ok", string entity = C.SyncEntity.Feedback, string? key = null) =>
        SyncTestKit.Change(entity, Guid.NewGuid(), 1, key == null ? new { act } : new { act, key });

    private async Task<List<SyncLog>> LogsAsync(long userId)
    {
        await using var ctx = Kit.NewContext();
        return await ctx.SyncLogs.AsNoTracking().Where(l => l.UserId == userId).ToListAsync();
    }

    public static TheoryData<string> KhungSaiCases => ["null", "rong", "101", "entityLa", "uidSai"];

    [Theory]
    [MemberData(nameof(KhungSaiCases))]
    public async Task KhungSai_400_VaGhiSyncLog(string kind)
    {
        var (u, _) = await Kit.CreateUserAsync();
        var request = kind switch
        {
            "null" => new SyncPushRequestDto(null),
            "rong" => new SyncPushRequestDto([]),
            "101" => new SyncPushRequestDto(Enumerable.Range(0, C.Sync.PushBatch + 1).Select(_ => Item()).ToList()),
            "entityLa" => new SyncPushRequestDto([Item(entity: "khong_co")]),
            _ => new SyncPushRequestDto([Item() with { Uid = "khong-phai-guid" }]),
        };
        var run = NewRun();

        var ex = await Assert.ThrowsAsync<AppException>(() => run.Service.PushAsync(u, request));

        Assert.Equal((400, C.ErrorCodes.Validation), (ex.StatusCode, ex.ErrorCode));
        Assert.Empty(run.Calls); // khung sai ⇒ không xử lý mục nào
        var log = Assert.Single(await LogsAsync(u));
        Assert.Equal(400, log.HttpStatus);
    }

    [Fact]
    public async Task DungGioiHan100Muc_DuocNhan()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var items = Enumerable.Range(0, C.Sync.PushBatch).Select(_ => Item()).ToList();

        var result = await NewRun().Service.PushAsync(u, new SyncPushRequestDto(items));

        Assert.Equal(C.Sync.PushBatch, result.Results.Count);
    }

    [Fact]
    public async Task LapTheoThuTuGui_KetQuaCungThuTu()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var items = new[] { Item(entity: C.SyncEntity.Conversation), Item("ignore"), Item() };
        var run = NewRun();

        var result = await run.Service.PushAsync(u, new SyncPushRequestDto([.. items]));

        Assert.Equal(items.Select(i => i.Uid), run.Calls);
        Assert.Equal(items.Select(i => (i.Entity, i.Uid)), result.Results.Select(r => (r.Entity, r.Uid)));
        Assert.Equal([C.PushStatus.Applied, C.PushStatus.Ignored, C.PushStatus.Applied], result.Results.Select(r => r.Status));
    }

    [Fact]
    public async Task AppException_ChiMucDo_Rejected_HoacRetry()
    {
        var (u, _) = await Kit.CreateUserAsync();

        var r = (await NewRun().Service.PushAsync(u, new SyncPushRequestDto([Item("forbid"), Item("parent"), Item()]))).Results;

        Assert.Equal((C.PushStatus.Rejected, C.ErrorCodes.Forbidden), (r[0].Status, r[0].ErrorCode));
        Assert.Equal((C.PushStatus.Retry, C.ErrorCodes.ParentMissing), (r[1].Status, r[1].ErrorCode)); // lỗi tạm ⇒ app gửi lại
        Assert.Equal((C.PushStatus.Applied, (string?)null), (r[2].Status, r[2].ErrorCode));
    }

    [Fact]
    public async Task ExceptionLa_ChiMucDo_Retry_ServerError()
    {
        var (u, _) = await Kit.CreateUserAsync();

        var r = (await NewRun().Service.PushAsync(u, new SyncPushRequestDto([Item(), Item("crash"), Item()]))).Results;

        Assert.Equal([C.PushStatus.Applied, C.PushStatus.Retry, C.PushStatus.Applied], r.Select(x => x.Status));
        Assert.Equal(C.ErrorCodes.Server, r[1].ErrorCode);
    }

    [Fact]
    public async Task MucLoi_KhongDeLaiThayDoiDo_ChoMucSau()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var dirty = $"test.{Guid.NewGuid():N}";
        var clean = $"test.{Guid.NewGuid():N}";

        // Mục 1 thêm 1 dòng (chưa lưu) rồi lỗi; mục 2 SaveChanges ⇒ KHÔNG được ghi luôn dòng của mục 1
        await NewRun().Service.PushAsync(u, new SyncPushRequestDto([Item("crash", key: dirty), Item("ok", key: clean)]));

        await using var ctx = Kit.NewContext();
        Assert.False(await ctx.AppSettings.AnyAsync(s => s.SettingKey == dirty));
        Assert.True(await ctx.AppSettings.AnyAsync(s => s.SettingKey == clean));
    }

    [Fact]
    public async Task SyncLog_DemDu4TrangThai_ErrorsChiMucLoi()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var items = new[] { Item(), Item("ignore"), Item("parent"), Item("forbid"), Item() };

        await NewRun().Service.PushAsync(u, new SyncPushRequestDto([.. items]));

        var log = Assert.Single(await LogsAsync(u));
        Assert.Equal((5, 2, 1, 1, 1, 200), (log.ItemCount, log.AppliedCount, log.IgnoredCount, log.RetryCount, log.RejectedCount, log.HttpStatus));
        Assert.True(log.DurationMs >= 0);
        var errors = JsonDocument.Parse(log.Errors!).RootElement.EnumerateArray().ToList();
        Assert.Equal([items[2].Uid, items[3].Uid], errors.Select(e => e.GetProperty("uid").GetString()));
        Assert.Equal(C.ErrorCodes.ParentMissing, errors[0].GetProperty("errorCode").GetString());
        Assert.Equal(C.PushStatus.Rejected, errors[1].GetProperty("status").GetString());
    }

    [Fact]
    public async Task KhongCoMucLoi_ErrorsNull()
    {
        var (u, _) = await Kit.CreateUserAsync();

        await NewRun().Service.PushAsync(u, new SyncPushRequestDto([Item()]));

        Assert.Null(Assert.Single(await LogsAsync(u)).Errors);
    }
}
