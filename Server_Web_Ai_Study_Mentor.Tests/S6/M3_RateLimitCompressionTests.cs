using System.Reflection;
using System.Security.Claims;
using System.Text.RegularExpressions;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.RateLimiting;
using Server_Web_Ai_Study_Mentor.Controllers.Api;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S6;

/// <summary>S6-M3 — rate limit <c>/sync/*</c> 60 request / phút / user (D7d) + nén gzip (D9) (11 Mục 3.8, 3.10).</summary>
[Trait("Module", "S6-M3")]
[Trait("Task", "S6-M3-T1")]
public class M3_RateLimitCompressionTests
{
    private static HttpContext RequestOf(string userId) =>
        new DefaultHttpContext { User = new ClaimsPrincipal(new ClaimsIdentity([new Claim(C.Claims.UserId, userId)], "test")) };

    [Fact]
    public void Limiter_60LanTrongPhut_Lan61BiChan()
    {
        using var limiter = RateLimitSetup.CreateSyncLimiter();
        var request = RequestOf("1");

        for (var i = 0; i < RateLimitSetup.SyncPermitPerMinute; i++)
            Assert.True(limiter.AttemptAcquire(request).IsAcquired, $"lần {i + 1} phải được");

        Assert.False(limiter.AttemptAcquire(request).IsAcquired); // lần 61 ⇒ 429
    }

    [Fact]
    public void Limiter_TheoTungUser()
    {
        using var limiter = RateLimitSetup.CreateSyncLimiter();
        for (var i = 0; i <= RateLimitSetup.SyncPermitPerMinute; i++) limiter.AttemptAcquire(RequestOf("1"));

        Assert.True(limiter.AttemptAcquire(RequestOf("2")).IsAcquired); // user khác không bị ảnh hưởng
    }

    [Fact]
    public void ChiSyncApiCoGioiHan()
    {
        Assert.Equal(RateLimitSetup.SyncPolicy, typeof(SyncApiController).GetCustomAttribute<EnableRateLimitingAttribute>()?.PolicyName);
        foreach (var t in new[] { typeof(ConfigApiController), typeof(LeaderboardApiController), typeof(AccountApiController) })
            Assert.Null(t.GetCustomAttribute<EnableRateLimitingAttribute>());
    }

    [Fact]
    public void ProgramCs_DangKy_VaThuTuMiddleware()
    {
        var program = File.ReadAllText(Path.Combine(RepoPaths.ServerSourceRoot, "Program.cs"));
        int At(string code)
        {
            var m = Regex.Match(program, Regex.Escape(code));
            Assert.True(m.Success, $"Program.cs thiếu {code}");
            return m.Index;
        }

        At("AddSyncRateLimiter()");
        Assert.Matches(@"AddResponseCompression\(o => o\.EnableForHttps = true\)", program);
        // Nén đặt sớm; giới hạn sau khi xác thực (cần claim user_id), trước phân quyền
        Assert.True(At("app.UseResponseCompression()") < At("app.UseRouting()"));
        Assert.True(At("app.UseAuthentication()") < At("app.UseRateLimiter()"));
        Assert.True(At("app.UseRateLimiter()") < At("app.UseAuthorization()"));
    }
}
