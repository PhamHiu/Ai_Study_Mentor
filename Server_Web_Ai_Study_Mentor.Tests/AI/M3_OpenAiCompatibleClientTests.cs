using System.Net;
using System.Text;
using System.Text.Json;
using Microsoft.Extensions.Logging.Abstractions;
using Server_Web_Ai_Study_Mentor.Integrations;
using Server_Web_Ai_Study_Mentor.Interfaces.Integrations;

namespace Server_Web_Ai_Study_Mentor.Tests.AI;

/// <summary>SA-M3 — <c>OpenAiCompatibleClient</c>: gọi API kiểu OpenAI (Vilao) — stream chat + tạo ảnh. Dùng handler HTTP giả.</summary>
[Trait("Module", "SA-M3")]
public class M3_OpenAiCompatibleClientTests
{
    /// <summary>Handler giả: ghi lại request, trả response do test dựng.</summary>
    private sealed class FakeHandler(Func<HttpRequestMessage, CancellationToken, Task<HttpResponseMessage>> respond) : HttpMessageHandler
    {
        public HttpRequestMessage? Request;
        public string? Body;

        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
        {
            Request = request;
            Body = request.Content == null ? null : await request.Content.ReadAsStringAsync(ct);
            return await respond(request, ct);
        }
    }

    private static readonly AiTarget DeepSeek = new("deepseek", "deepseek-v4.1-flash", "https://api.test/v1/", "sk-1");
    private static readonly AiTarget Vilao = new("vilao", "vgpt/gpt-6.1-sol", "https://api.test/v1", "sk-2");
    private static readonly AiChatCall Call = new("Bạn là gia sư", "1+1=?", null, null, 1500);

    private static (OpenAiCompatibleClient Client, FakeHandler Handler) Make(HttpStatusCode status, string body, string mediaType = "text/event-stream")
    {
        var handler = new FakeHandler((_, _) => Task.FromResult(new HttpResponseMessage(status)
        {
            Content = new StringContent(body, Encoding.UTF8, mediaType)
        }));
        return (new OpenAiCompatibleClient(new HttpClient(handler), NullLogger<OpenAiCompatibleClient>.Instance), handler);
    }

    private static string Sse(params string[] payloads) => string.Concat(payloads.Select(p => $"data: {p}\n\n"));
    private static string Delta(string text) => JsonSerializer.Serialize(new { choices = new[] { new { delta = new { content = text } } } });
    private const string Usage = """{"choices":[],"usage":{"prompt_tokens":12,"completion_tokens":34}}""";

    [Fact]
    [Trait("Task", "SA-M3-T1")]
    public async Task Chat_GuiDungUrlHeaderBody()
    {
        var (client, h) = Make(HttpStatusCode.OK, Sse(Delta("2"), "[DONE]"));

        await client.StreamChatAsync(DeepSeek, Call, _ => Task.CompletedTask, CancellationToken.None);

        Assert.Equal(HttpMethod.Post, h.Request!.Method);
        Assert.Equal("https://api.test/v1/chat/completions", h.Request.RequestUri!.ToString());
        Assert.Equal("Bearer sk-1", h.Request.Headers.Authorization!.ToString());
        using var doc = JsonDocument.Parse(h.Body!);
        var b = doc.RootElement;
        Assert.Equal("deepseek-v4.1-flash", b.GetProperty("model").GetString());
        Assert.Equal(1500, b.GetProperty("max_tokens").GetInt32());
        Assert.Equal(0.2, b.GetProperty("temperature").GetDouble());
        Assert.True(b.GetProperty("stream").GetBoolean());
        Assert.True(b.GetProperty("stream_options").GetProperty("include_usage").GetBoolean());
        Assert.Equal("disabled", b.GetProperty("thinking").GetProperty("type").GetString()); // deepseek ⇒ tắt suy nghĩ
        var messages = b.GetProperty("messages");
        Assert.Equal(2, messages.GetArrayLength());
        Assert.Equal("system", messages[0].GetProperty("role").GetString());
        Assert.Equal("Bạn là gia sư", messages[0].GetProperty("content").GetString());
        Assert.Equal("user", messages[1].GetProperty("role").GetString());
        Assert.Equal("1+1=?", messages[1].GetProperty("content").GetString());
    }

    [Fact]
    [Trait("Task", "SA-M3-T1")]
    public async Task Chat_KhongPhaiDeepSeek_KhongGuiThinking_KhongSystemRong()
    {
        var (client, h) = Make(HttpStatusCode.OK, Sse(Delta("x")));

        await client.StreamChatAsync(Vilao, Call with { SystemPrompt = "" }, _ => Task.CompletedTask, CancellationToken.None);

        using var doc = JsonDocument.Parse(h.Body!);
        Assert.False(doc.RootElement.TryGetProperty("thinking", out _));
        Assert.Equal(1, doc.RootElement.GetProperty("messages").GetArrayLength());
    }

    [Fact]
    [Trait("Task", "SA-M3-T1")]
    public async Task Chat_CoAnh_GuiImageUrlDataUri()
    {
        var (client, h) = Make(HttpStatusCode.OK, Sse(Delta("x")));

        await client.StreamChatAsync(Vilao, Call with { ImageMimeType = "image/jpeg", ImageBase64 = "QUJD" }, _ => Task.CompletedTask, CancellationToken.None);

        using var doc = JsonDocument.Parse(h.Body!);
        var content = doc.RootElement.GetProperty("messages")[1].GetProperty("content");
        Assert.Equal(JsonValueKind.Array, content.ValueKind);
        Assert.Equal("text", content[0].GetProperty("type").GetString());
        Assert.Equal("1+1=?", content[0].GetProperty("text").GetString());
        Assert.Equal("image_url", content[1].GetProperty("type").GetString());
        Assert.Equal("data:image/jpeg;base64,QUJD", content[1].GetProperty("image_url").GetProperty("url").GetString());
    }

    [Fact]
    [Trait("Task", "SA-M3-T2")]
    public async Task Chat_DocSse_GhepDelta_LayUsageSauDone_BoDongRac()
    {
        var body = ": ping\n\n" + Sse(Delta("```json\n{\"a\":"), "khong-phai-json", Delta("1}\n```"), "[DONE]", Usage);
        var (client, _) = Make(HttpStatusCode.OK, body);
        var deltas = new List<string>();

        var r = await client.StreamChatAsync(Vilao, Call, d => { deltas.Add(d); return Task.CompletedTask; }, CancellationToken.None);

        Assert.True(r.Success);
        Assert.Equal(["```json\n{\"a\":", "1}\n```"], deltas);
        Assert.Equal("{\"a\":1}", r.Text); // bỏ rào ```json (app parse JSON)
        Assert.Equal((12, 34), (r.InputTokens, r.OutputTokens));
        Assert.Equal(200, r.HttpStatus);
    }

    [Theory]
    [Trait("Task", "SA-M3-T3")]
    [InlineData(HttpStatusCode.PaymentRequired)]
    [InlineData(HttpStatusCode.TooManyRequests)]
    [InlineData(HttpStatusCode.InternalServerError)]
    [InlineData(HttpStatusCode.ServiceUnavailable)]
    public async Task Chat_LoiHttp_TraLoiDungMa(HttpStatusCode status)
    {
        var (client, _) = Make(status, """{"error":"het han muc"}""", "application/json");

        var r = await client.StreamChatAsync(Vilao, Call, _ => Task.CompletedTask, CancellationToken.None);

        Assert.False(r.Success);
        Assert.Equal((int)status, r.HttpStatus);
        Assert.Contains(((int)status).ToString(), r.Error);
    }

    [Fact]
    [Trait("Task", "SA-M3-T3")]
    public async Task Chat_NoiDungRong_LaLoi()
    {
        var (client, _) = Make(HttpStatusCode.OK, Sse(Usage, "[DONE]"));

        var r = await client.StreamChatAsync(Vilao, Call, _ => Task.CompletedTask, CancellationToken.None);

        Assert.False(r.Success);
        Assert.Contains("rỗng", r.Error);
    }

    [Fact]
    [Trait("Task", "SA-M3-T4")]
    public async Task Chat_QuaThoiGianCho_LaLoi_KhongNem()
    {
        var handler = new FakeHandler(async (_, ct) => { await Task.Delay(Timeout.Infinite, ct); return null!; });
        var client = new OpenAiCompatibleClient(new HttpClient(handler), NullLogger<OpenAiCompatibleClient>.Instance)
        {
            IdleTimeout = TimeSpan.FromMilliseconds(100)
        };

        var r = await client.StreamChatAsync(Vilao, Call, _ => Task.CompletedTask, CancellationToken.None);

        Assert.False(r.Success);
        Assert.Null(r.HttpStatus);
        Assert.Contains("timeout", r.Error, StringComparison.OrdinalIgnoreCase);
    }

    [Fact]
    [Trait("Task", "SA-M3-T4")]
    public async Task Chat_LoiMang_LaLoi_KhongNem()
    {
        var handler = new FakeHandler((_, _) => throw new HttpRequestException("mat mang"));
        var client = new OpenAiCompatibleClient(new HttpClient(handler), NullLogger<OpenAiCompatibleClient>.Instance);

        var r = await client.StreamChatAsync(Vilao, Call, _ => Task.CompletedTask, CancellationToken.None);

        Assert.False(r.Success);
        Assert.Contains("mat mang", r.Error);
    }

    [Fact]
    [Trait("Task", "SA-M3-T4")]
    public async Task Chat_AppHuy_NemOperationCanceled()
    {
        var handler = new FakeHandler(async (_, ct) => { await Task.Delay(Timeout.Infinite, ct); return null!; });
        var client = new OpenAiCompatibleClient(new HttpClient(handler), NullLogger<OpenAiCompatibleClient>.Instance);
        using var cts = new CancellationTokenSource(TimeSpan.FromMilliseconds(100));

        await Assert.ThrowsAnyAsync<OperationCanceledException>(() =>
            client.StreamChatAsync(Vilao, Call, _ => Task.CompletedTask, cts.Token));
    }

    [Fact]
    [Trait("Task", "SA-M3-T5")]
    public async Task Anh_GuiDung_DocUrl()
    {
        var (client, h) = Make(HttpStatusCode.OK, """{"data":[{"url":"https://img.test/a.png"}]}""", "application/json");
        var target = new AiTarget("vilao", "bh5/img", "https://api.test/v1", "sk-3");

        var r = await client.GenerateImageAsync(target, "  con mèo  ", CancellationToken.None);

        Assert.True(r.Success);
        Assert.Equal("https://img.test/a.png", r.Text);
        Assert.Equal("https://api.test/v1/images/generations", h.Request!.RequestUri!.ToString());
        Assert.Equal("Bearer sk-3", h.Request.Headers.Authorization!.ToString());
        using var doc = JsonDocument.Parse(h.Body!);
        Assert.Equal("bh5/img", doc.RootElement.GetProperty("model").GetString());
        Assert.Equal("con mèo", doc.RootElement.GetProperty("prompt").GetString());
    }

    [Fact]
    [Trait("Task", "SA-M3-T5")]
    public async Task Anh_LoiHttp_HoacKhongCoUrl_LaLoi()
    {
        var (client, _) = Make(HttpStatusCode.TooManyRequests, "{}", "application/json");
        var r1 = await client.GenerateImageAsync(Vilao, "x", CancellationToken.None);
        Assert.False(r1.Success);
        Assert.Equal(429, r1.HttpStatus);

        var (client2, _) = Make(HttpStatusCode.OK, """{"data":[]}""", "application/json");
        var r2 = await client2.GenerateImageAsync(Vilao, "x", CancellationToken.None);
        Assert.False(r2.Success);
    }
}
