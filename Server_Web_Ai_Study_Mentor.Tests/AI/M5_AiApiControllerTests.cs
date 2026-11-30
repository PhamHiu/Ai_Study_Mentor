using System.Reflection;
using System.Security.Claims;
using System.Text;
using System.Text.RegularExpressions;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Microsoft.AspNetCore.RateLimiting;
using Server_Web_Ai_Study_Mentor.Controllers.Api;
using Server_Web_Ai_Study_Mentor.DTOs.Ai;
using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.AI;

/// <summary>SA-M5 — <c>AiApiController</c> (<c>POST /api/v1/ai/chat</c> SSE, <c>/ai/image</c>) + rate limit <c>ai</c> + đăng ký trong Program.cs.</summary>
[Trait("Module", "SA-M5")]
public class M5_AiApiControllerTests
{
    private static readonly AiUsageLogDto Usage = new("chat", "deepseek", "m", "success", "2026-11-29T00:00:00.0000000Z", 1, 2);

    /// <summary>Service giả: phát vài sự kiện cố định qua writer.</summary>
    private sealed class FakeAi : IAiProxyService
    {
        public (long User, AiChatRequestDto Req)? Chat;
        public async Task ChatAsync(long userId, AiChatRequestDto request, IAiStreamWriter writer, CancellationToken ct)
        {
            Chat = (userId, request);
            await writer.DeltaAsync("Xin ");
            await writer.RestartAsync();
            await writer.DeltaAsync("chào");
            await writer.DoneAsync(new AiChatDoneDto("chào", "u-1", Usage));
        }

        public Task<AiImageResultDto> ImageAsync(long userId, AiImageRequestDto request, CancellationToken ct) =>
            Task.FromResult(new AiImageResultDto("https://img/a.png", "u-2", Usage with { Feature = "image_gen" }));
    }

    private static (AiApiController Controller, DefaultHttpContext Http, FakeAi Ai) Make()
    {
        var ai = new FakeAi();
        var http = new DefaultHttpContext
        {
            User = new ClaimsPrincipal(new ClaimsIdentity([new Claim(C.Claims.UserId, "42")], "test")),
            Response = { Body = new MemoryStream() },
        };
        return (new AiApiController(ai) { ControllerContext = new ControllerContext { HttpContext = http } }, http, ai);
    }

    private static string BodyOf(HttpContext http)
    {
        http.Response.Body.Position = 0;
        return new StreamReader(http.Response.Body, Encoding.UTF8).ReadToEnd();
    }

    [Fact]
    [Trait("Task", "SA-M5-T1")]
    public void Controller_Route_Policy_RateLimit_GioiHanBody()
    {
        var t = typeof(AiApiController);
        Assert.True(t.IsSubclassOf(typeof(ApiBaseController)));   // JWT + policy Student
        Assert.Equal("api/v1/ai", t.GetCustomAttribute<RouteAttribute>()?.Template);
        Assert.Equal(RateLimitSetup.AiPolicy, t.GetCustomAttribute<EnableRateLimitingAttribute>()?.PolicyName);

        var chat = t.GetMethod(nameof(AiApiController.Chat))!;
        Assert.Equal("chat", chat.GetCustomAttribute<HttpPostAttribute>()?.Template);
        var size = Assert.Single(chat.CustomAttributes, a => a.AttributeType == typeof(RequestSizeLimitAttribute));
        Assert.Equal(AiApiController.MaxChatBodyBytes, (long)size.ConstructorArguments[0].Value!);
        Assert.Equal(12L * 1024 * 1024, AiApiController.MaxChatBodyBytes);
        Assert.Equal("image", t.GetMethod(nameof(AiApiController.Image))!.GetCustomAttribute<HttpPostAttribute>()?.Template);
    }

    [Fact]
    [Trait("Task", "SA-M5-T2")]
    public async Task Chat_GhiSseDungDinhDang()
    {
        var (controller, http, ai) = Make();
        var req = new AiChatRequestDto("chat", "hi");

        await controller.Chat(req, CancellationToken.None);

        Assert.Equal((42L, req), ai.Chat);
        Assert.Equal("text/event-stream; charset=utf-8", http.Response.ContentType);
        Assert.Equal("no-cache", http.Response.Headers.CacheControl.ToString());
        Assert.Equal("no", http.Response.Headers["X-Accel-Buffering"].ToString());
        Assert.Equal(
            "event: delta\ndata: {\"text\":\"Xin \"}\n\n" +
            "event: restart\ndata: {}\n\n" +
            "event: delta\ndata: {\"text\":\"chào\"}\n\n" +
            "event: done\ndata: {\"text\":\"chào\",\"usageUid\":\"u-1\",\"usage\":{\"feature\":\"chat\",\"provider\":\"deepseek\",\"model\":\"m\",\"status\":\"success\",\"createdAt\":\"2026-11-29T00:00:00.0000000Z\",\"inputTokens\":1,\"outputTokens\":2,\"errorMessage\":null,\"keyRef\":null,\"quotaGroup\":null}}\n\n",
            BodyOf(http));
    }

    [Fact]
    [Trait("Task", "SA-M5-T2")]
    public async Task SseWriter_Error_GhiApiResponseFail()
    {
        var http = new DefaultHttpContext { Response = { Body = new MemoryStream() } };

        await new SseStreamWriter(http.Response).ErrorAsync(C.ErrorCodes.PaymentRequired, "hết tiền");

        Assert.Equal("event: error\ndata: {\"success\":false,\"message\":\"hết tiền\",\"data\":null,\"errorCode\":\"PAYMENT_REQUIRED\"}\n\n", BodyOf(http));
    }

    [Fact]
    [Trait("Task", "SA-M5-T3")]
    public async Task Image_TraApiResponseOk()
    {
        var (controller, _, _) = Make();

        var result = await controller.Image(new AiImageRequestDto("mèo"), CancellationToken.None);

        Assert.True(result.Value!.Success);
        Assert.Equal("https://img/a.png", result.Value.Data!.Url);
    }

    [Fact]
    [Trait("Task", "SA-M5-T4")]
    public void LimiterAi_30LanTrongPhut_TheoUser()
    {
        using var limiter = RateLimitSetup.CreateAiLimiter();
        HttpContext Of(string u) => new DefaultHttpContext { User = new ClaimsPrincipal(new ClaimsIdentity([new Claim(C.Claims.UserId, u)], "t")) };

        Assert.Equal(30, RateLimitSetup.AiPermitPerMinute);
        for (var i = 0; i < RateLimitSetup.AiPermitPerMinute; i++) Assert.True(limiter.AttemptAcquire(Of("1")).IsAcquired);
        Assert.False(limiter.AttemptAcquire(Of("1")).IsAcquired);
        Assert.True(limiter.AttemptAcquire(Of("2")).IsAcquired);
    }

    [Fact]
    [Trait("Task", "SA-M5-T5")]
    public void ProgramCs_DangKyAi()
    {
        var program = File.ReadAllText(Path.Combine(RepoPaths.ServerSourceRoot, "Program.cs"));
        foreach (var line in new[]
        {
            "AddDataProtection()", "AddSingleton<AiKeyProtector>()", "AddSingleton<AiProviderHealth>()",
            "AddHttpClient<IAiClient, OpenAiCompatibleClient>(", "AddScoped<IAiUsageRepository, AiUsageRepository>()",
            "AddScoped<IAiProxyService, AiProxyService>()",
        })
            Assert.Contains(line, program);
        // HttpClient AI không tự cắt giờ (OpenAiCompatibleClient tự đo idle) — mặc định 100 s sẽ cắt câu trả lời dài
        Assert.Matches(new Regex(@"AddHttpClient<IAiClient, OpenAiCompatibleClient>\(c => c\.Timeout = Timeout\.InfiniteTimeSpan\)"), program);
    }
}
