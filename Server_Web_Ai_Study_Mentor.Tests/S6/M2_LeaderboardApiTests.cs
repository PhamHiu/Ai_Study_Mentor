using System.Reflection;
using System.Security.Claims;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Server_Web_Ai_Study_Mentor.Controllers.Api;
using Server_Web_Ai_Study_Mentor.DTOs.Gamification;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S6;

/// <summary>S6-M2 — <c>GET /api/v1/leaderboard</c> (05 Mục 5.8).</summary>
[Trait("Module", "S6-M2")]
[Trait("Task", "S6-M2-T1")]
public class M2_LeaderboardApiTests
{
    private sealed class FakeService : IGamificationService
    {
        public long? UserId;
        public readonly LeaderboardDto Result = new("2030-01-06T17:00:00.0000000Z", "2030-01-13T17:00:00.0000000Z", [], null);

        public Task<LeaderboardDto> GetLeaderboardAsync(long userId, CancellationToken ct = default)
        {
            UserId = userId;
            return Task.FromResult(Result);
        }
    }

    [Fact]
    public void Controller_KeThuaApiBase_DungRoute()
    {
        var t = typeof(LeaderboardApiController);
        Assert.True(t.IsSubclassOf(typeof(ApiBaseController)));
        Assert.Equal("api/v1/leaderboard", t.GetCustomAttribute<RouteAttribute>()?.Template);
        var action = Assert.Single(t.GetMethods(BindingFlags.Public | BindingFlags.Instance | BindingFlags.DeclaredOnly),
            m => m.GetCustomAttribute<HttpGetAttribute>() != null);
        Assert.Null(action.GetCustomAttribute<HttpGetAttribute>()!.Template);
    }

    [Fact]
    public async Task Get_GoiServiceDungUser_TraApiResponseOk()
    {
        var service = new FakeService();
        var controller = new LeaderboardApiController(service)
        {
            ControllerContext = new ControllerContext
            {
                HttpContext = new DefaultHttpContext { User = new ClaimsPrincipal(new ClaimsIdentity([new Claim(C.Claims.UserId, "42")], "test")) }
            }
        };

        var result = await controller.Get(CancellationToken.None);

        Assert.Equal(42L, service.UserId);
        Assert.True(result.Value!.Success);
        Assert.Same(service.Result, result.Value.Data);
    }

    [Fact]
    public void ProgramCs_DangKyLeaderboard()
    {
        var program = File.ReadAllText(Path.Combine(RepoPaths.ServerSourceRoot, "Program.cs"));

        Assert.Contains("AddScoped<ILeaderboardRepository, LeaderboardRepository>()", program);
        Assert.Contains("AddScoped<IGamificationService, GamificationService>()", program);
        Assert.Contains("AddSingleton(TimeProvider.System)", program);
    }
}
