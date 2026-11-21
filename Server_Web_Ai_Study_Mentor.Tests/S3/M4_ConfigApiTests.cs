using System.Reflection;
using System.Security.Claims;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Server_Web_Ai_Study_Mentor.Controllers.Api;
using Server_Web_Ai_Study_Mentor.DTOs.Config;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S3;

/// <summary>S3-M4 — <c>ConfigApiController</c>: <c>GET /api/v1/config?version=</c> (05 Mục 5.7).</summary>
[Trait("Module", "S3-M4")]
[Trait("Task", "S3-M4-T1")]
public class M4_ConfigApiTests
{
    /// <summary>Service giả: ghi lại tham số nhận được, trả 1 DTO cố định.</summary>
    private sealed class FakeSettingService : ISettingService
    {
        public (long UserId, long? Version)? Call;
        public readonly ConfigResponseDto Result = new(false, 13, C.SyncEntity.Order.ToDictionary(e => e, _ => 0L));

        public Task<ConfigResponseDto> GetConfigAsync(long userId, long? version, CancellationToken ct = default)
        {
            Call = (userId, version);
            return Task.FromResult(Result);
        }
    }

    [Fact]
    public void Controller_KeThuaApiBase_DungRoute()
    {
        var t = typeof(ConfigApiController);
        // Kế thừa ApiBaseController ⇒ policy Student: 401 / 403 ACCOUNT_LOCKED dùng chung (đã kiểm ở S1)
        Assert.True(t.IsSubclassOf(typeof(ApiBaseController)));
        Assert.Equal("api/v1/config", t.GetCustomAttribute<RouteAttribute>()?.Template);

        var action = Assert.Single(t.GetMethods(BindingFlags.Public | BindingFlags.Instance | BindingFlags.DeclaredOnly),
            m => m.GetCustomAttribute<HttpGetAttribute>() != null);
        Assert.Null(action.GetCustomAttribute<HttpGetAttribute>()!.Template);
        var version = action.GetParameters().First();
        Assert.Equal(("version", typeof(long?)), (version.Name, version.ParameterType));
        Assert.NotNull(version.GetCustomAttribute<FromQueryAttribute>());
    }

    [Fact]
    public async Task Get_GoiServiceDungUser_TraApiResponseOk()
    {
        var service = new FakeSettingService();
        var controller = new ConfigApiController(service)
        {
            ControllerContext = new ControllerContext
            {
                HttpContext = new DefaultHttpContext
                {
                    User = new ClaimsPrincipal(new ClaimsIdentity([new Claim(C.Claims.UserId, "42")], "test"))
                }
            }
        };

        var result = await controller.Get(12, CancellationToken.None);

        Assert.Equal((42L, (long?)12), service.Call);
        var body = result.Value!;
        Assert.True(body.Success);
        Assert.Same(service.Result, body.Data);
    }
}
