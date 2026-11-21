using System.Reflection;
using System.Runtime.CompilerServices;
using System.Security.Claims;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Server_Web_Ai_Study_Mentor.Controllers.Api;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S4;

/// <summary>S4-M8 — <c>SyncApiController</c> (<c>POST /api/v1/sync/push</c>) + đăng ký đủ 10 handler.</summary>
[Trait("Module", "S4-M8")]
[Trait("Task", "S4-M8-T1")]
public class M8_SyncApiTests
{
    private sealed class FakeSyncService : ISyncService
    {
        public (long UserId, SyncPushRequestDto Request)? Call;
        public readonly SyncPushResultDto Result = new([new SyncChangeResultDto("xp", Guid.NewGuid().ToString(), C.PushStatus.Applied)]);

        public Task<SyncPushResultDto> PushAsync(long userId, SyncPushRequestDto request, CancellationToken ct = default)
        {
            Call = (userId, request);
            return Task.FromResult(Result);
        }

        public Task<SyncPullResponseDto> PullAsync(long userId, string? entity, long after, int? limit, CancellationToken ct = default) => throw new NotSupportedException();
    }

    private static readonly Type[] HandlerTypes = typeof(ISyncHandler).Assembly.GetTypes()
        .Where(t => t is { IsClass: true, IsAbstract: false } && typeof(ISyncHandler).IsAssignableFrom(t))
        .ToArray();

    [Fact]
    public void Controller_KeThuaApiBase_DungRoute()
    {
        var t = typeof(SyncApiController);
        Assert.True(t.IsSubclassOf(typeof(ApiBaseController))); // JWT + policy Student (401 / 403 dùng chung)
        Assert.Equal("api/v1/sync", t.GetCustomAttribute<RouteAttribute>()?.Template);

        var action = Assert.Single(t.GetMethods(BindingFlags.Public | BindingFlags.Instance | BindingFlags.DeclaredOnly),
            m => m.GetCustomAttribute<HttpPostAttribute>() != null);
        Assert.Equal("push", action.GetCustomAttribute<HttpPostAttribute>()!.Template);
        Assert.Equal(typeof(SyncPushRequestDto), action.GetParameters()[0].ParameterType);
    }

    [Fact]
    public async Task Push_GoiServiceDungUser_TraApiResponseOk()
    {
        var service = new FakeSyncService();
        var controller = new SyncApiController(service)
        {
            ControllerContext = new ControllerContext
            {
                HttpContext = new DefaultHttpContext
                {
                    User = new ClaimsPrincipal(new ClaimsIdentity([new Claim(C.Claims.UserId, "42")], "test"))
                }
            }
        };
        var request = new SyncPushRequestDto([]);

        var result = await controller.Push(request, CancellationToken.None);

        Assert.Equal(42L, service.Call!.Value.UserId);
        Assert.Same(request, service.Call.Value.Request);
        Assert.True(result.Value!.Success);
        Assert.Same(service.Result, result.Value.Data);
    }

    [Fact]
    public void Du10Handler_MoiEntity1Handler()
    {
        // Entity là hằng số trong getter ⇒ đọc được trên object chưa chạy constructor
        var entities = HandlerTypes.Select(t => ((ISyncHandler)RuntimeHelpers.GetUninitializedObject(t)).Entity).ToList();

        Assert.Equal(C.SyncEntity.All.Order(), entities.Order());
    }

    [Fact]
    public void ProgramCs_DangKyDuHandler()
    {
        var program = File.ReadAllText(Path.Combine(RepoPaths.ServerSourceRoot, "Program.cs"));

        Assert.All(HandlerTypes, t => Assert.Contains($"AddScoped<ISyncHandler, {t.Name}>()", program));
        Assert.Contains("AddScoped<ISyncService, SyncService>()", program);
    }
}
