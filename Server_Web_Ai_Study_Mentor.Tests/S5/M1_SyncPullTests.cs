using System.Reflection;
using System.Security.Claims;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Extensions.Logging.Abstractions;
using Server_Web_Ai_Study_Mentor.Controllers.Api;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.Services.Sync;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S5;

/// <summary>S5-M1 — khung pull: <c>SyncPage</c> (quét rồi lọc — P1), <c>SyncService.PullAsync</c> (tham số), <c>GET /sync/pull</c> (11 Mục 2.6).</summary>
[Trait("Module", "S5-M1")]
[Trait("Task", "S5-M1-T1")]
public class M1_SyncPullTests
{
    private sealed record Row(long Seq, bool Visible = true);

    /// <summary>Handler giả: ghi lại tham số nhận được.</summary>
    private sealed class FakeHandler(string entity) : ISyncHandler
    {
        public (long UserId, long After, int Limit)? Call;
        public string Entity => entity;
        public Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct = default) => throw new NotSupportedException();

        public Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct = default)
        {
            Call = (userId, after, limit);
            return Task.FromResult(new SyncPullResponseDto([], after, false));
        }
    }

    // PullAsync không dùng unitOfWork / sync_logs ⇒ để null
    private static (SyncService Service, FakeHandler Handler) NewService()
    {
        var handler = new FakeHandler(C.SyncEntity.Message);
        return (new SyncService([handler], null!, null!, NullLogger<SyncService>.Instance), handler);
    }

    private static SyncPullResponseDto Page(IEnumerable<Row> scanned, long after, int limit) =>
        SyncPage<Row>.From(scanned.ToList(), limit)
            .ToResponse(after, r => r.Seq, rows => rows.Where(r => r.Visible).Select(r => new SyncItemDto(r.Seq.ToString(), 1, r.Seq, new { })));

    // ── SyncPage ──

    [Fact]
    public void SyncPage_DuLimit_HasMore_NextAfterLaSeqCuoiCuaTrang()
    {
        // repository quét limit + 1 = 4 dòng
        var r = Page([new Row(11), new Row(12), new Row(15), new Row(20)], after: 10, limit: 3);

        Assert.Equal([11L, 12L, 15L], r.Items.Select(i => i.Seq));
        Assert.Equal((15L, true), (r.NextAfter, r.HasMore));
    }

    [Fact]
    public void SyncPage_ChuaDuLimit_HetDuLieu()
    {
        var r = Page([new Row(11), new Row(12)], after: 10, limit: 3);

        Assert.Equal((12L, false), (r.NextAfter, r.HasMore));
    }

    [Fact]
    public void SyncPage_Rong_NextAfterBangAfter()
    {
        var r = Page([], after: 42, limit: 3);

        Assert.Empty(r.Items);
        Assert.Equal((42L, false), (r.NextAfter, r.HasMore));
    }

    [Fact]
    public void SyncPage_LocSauKhiQuet_NextAfterVuotQuaDongBiLoc()
    {
        // P1: dòng 13 bị lọc (vd thông báo chưa gửi) nhưng con trỏ vẫn phải đi qua nó
        var r = Page([new Row(11), new Row(12), new Row(13, Visible: false)], after: 10, limit: 3);

        Assert.Equal([11L, 12L], r.Items.Select(i => i.Seq));
        Assert.Equal((13L, false), (r.NextAfter, r.HasMore));
    }

    [Fact]
    public void SyncTime_IsoUtcCoZ()
    {
        var local = new DateTime(2026, 11, 22, 15, 30, 0, DateTimeKind.Utc);

        Assert.Equal("2026-11-22T15:30:00.0000000Z", SyncTime.Format(local));
        Assert.EndsWith("Z", SyncTime.Format(DateTime.SpecifyKind(local, DateTimeKind.Unspecified)));
    }

    // ── SyncService.PullAsync ──

    public static TheoryData<string?, long> ThamSoSai => new() { { "khong_co", 0 }, { null, 0 }, { "", 0 }, { C.SyncEntity.Message, -1 } };

    [Theory]
    [MemberData(nameof(ThamSoSai))]
    public async Task ThamSoSai_400_KhongGoiHandler(string? entity, long after)
    {
        var (service, handler) = NewService();

        var ex = await Assert.ThrowsAsync<AppException>(() => service.PullAsync(7, entity, after, null));

        Assert.Equal((400, C.ErrorCodes.Validation), (ex.StatusCode, ex.ErrorCode));
        Assert.Null(handler.Call);
    }

    [Theory]
    [InlineData(null, 200)]
    [InlineData(50, 50)]
    [InlineData(0, 1)]
    [InlineData(-5, 1)]
    [InlineData(500, 200)]
    public async Task Limit_MacDinh200_KepTrong1Den200(int? limit, int expected)
    {
        var (service, handler) = NewService();

        await service.PullAsync(7, C.SyncEntity.Message, 12, limit);

        Assert.Equal((7L, 12L, expected), handler.Call);
    }

    // ── Controller ──

    [Fact]
    public void Controller_GetPull_DungRoute_ThamSoQuery()
    {
        var action = Assert.Single(typeof(SyncApiController).GetMethods(BindingFlags.Public | BindingFlags.Instance | BindingFlags.DeclaredOnly),
            m => m.GetCustomAttribute<HttpGetAttribute>() != null);

        Assert.Equal("pull", action.GetCustomAttribute<HttpGetAttribute>()!.Template);
        var ps = action.GetParameters().Where(p => p.ParameterType != typeof(CancellationToken)).ToList();
        Assert.Equal([("entity", typeof(string)), ("after", typeof(long)), ("limit", typeof(int?))], ps.Select(p => (p.Name!, p.ParameterType)));
        Assert.All(ps, p => Assert.NotNull(p.GetCustomAttribute<FromQueryAttribute>()));
        Assert.Equal(0L, ps[1].DefaultValue); // after mặc định 0 (máy mới đăng nhập)
    }

    private sealed class FakeSyncService : ISyncService
    {
        public (long, string?, long, int?)? Call;
        public readonly SyncPullResponseDto Result = new([], 5, false);
        public Task<SyncPushResultDto> PushAsync(long userId, SyncPushRequestDto request, CancellationToken ct = default) => throw new NotSupportedException();

        public Task<SyncPullResponseDto> PullAsync(long userId, string? entity, long after, int? limit, CancellationToken ct = default)
        {
            Call = (userId, entity, after, limit);
            return Task.FromResult(Result);
        }
    }

    [Fact]
    public async Task Pull_GoiServiceDungUser_TraApiResponseOk()
    {
        var service = new FakeSyncService();
        var controller = new SyncApiController(service)
        {
            ControllerContext = new ControllerContext
            {
                HttpContext = new DefaultHttpContext { User = new ClaimsPrincipal(new ClaimsIdentity([new Claim(C.Claims.UserId, "42")], "test")) }
            }
        };

        var result = await controller.Pull("xp", 9, 100, CancellationToken.None);

        Assert.Equal((42L, "xp", 9L, (int?)100), service.Call);
        Assert.True(result.Value!.Success);
        Assert.Same(service.Result, result.Value.Data);
    }
}
