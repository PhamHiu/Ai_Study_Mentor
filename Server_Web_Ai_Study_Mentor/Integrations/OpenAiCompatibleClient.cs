using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using Server_Web_Ai_Study_Mentor.Interfaces.Integrations;

namespace Server_Web_Ai_Study_Mentor.Integrations;

/// <summary>
/// Xem <see cref="IAiClient"/>. Chuyển từ app (<c>OpenAiProvider</c> + <c>ImageGenClient</c>) lên server: cùng body
/// (temperature 0.2, stream + include_usage, DeepSeek tắt "suy nghĩ"), cùng cách đọc SSE.
/// Hết giờ = không nhận được byte nào trong <see cref="IdleTimeout"/> (chữ về liên tục thì câu dài vẫn chạy tiếp).
/// </summary>
public class OpenAiCompatibleClient(HttpClient http, ILogger<OpenAiCompatibleClient> logger) : IAiClient
{
    /// <summary>= app cũ: readTimeout 20 s giữa 2 lần nhận dữ liệu.</summary>
    public TimeSpan IdleTimeout { get; init; } = TimeSpan.FromSeconds(20);
    /// <summary>Sinh ảnh chậm (~45 s).</summary>
    public TimeSpan ImageTimeout { get; init; } = TimeSpan.FromSeconds(120);

    public async Task<AiCallResult> StreamChatAsync(AiTarget target, AiChatCall call, Func<string, Task> onDelta, CancellationToken ct)
    {
        using var idle = CancellationTokenSource.CreateLinkedTokenSource(ct);
        idle.CancelAfter(IdleTimeout);
        try
        {
            using var request = Post(target, "chat/completions", ChatBody(target, call));
            using var response = await http.SendAsync(request, HttpCompletionOption.ResponseHeadersRead, idle.Token);
            if (!response.IsSuccessStatusCode) return await HttpError(response, target, idle.Token);

            var full = new StringBuilder();
            int input = 0, output = 0;
            await using var stream = await response.Content.ReadAsStreamAsync(idle.Token);
            using var reader = new StreamReader(stream, Encoding.UTF8);
            while (await reader.ReadLineAsync(idle.Token) is { } line)
            {
                idle.CancelAfter(IdleTimeout);
                if (!line.StartsWith("data:", StringComparison.Ordinal)) continue;
                var payload = line[5..].Trim();
                // Vilao có thể gửi gói `usage` SAU "[DONE]" ⇒ đọc tới khi luồng đóng
                if (payload.Length == 0 || payload == "[DONE]") continue;
                JsonNode? chunk;
                try { chunk = JsonNode.Parse(payload); } catch (JsonException) { continue; }

                var text = chunk?["choices"]?.AsArray().FirstOrDefault()?["delta"]?["content"]?.GetValue<string>();
                if (!string.IsNullOrEmpty(text))
                {
                    full.Append(text);
                    await onDelta(text);
                }
                if (chunk?["usage"] is JsonObject usage)
                {
                    input = usage["prompt_tokens"]?.GetValue<int>() ?? input;
                    output = usage["completion_tokens"]?.GetValue<int>() ?? output;
                }
            }

            var all = CleanJsonFence(full.ToString());
            return all.Length == 0
                ? new AiCallResult(false, "", input, output, 200, $"{target.Model} trả về nội dung rỗng")
                : new AiCallResult(true, all, input, output, 200, null);
        }
        catch (OperationCanceledException) when (!ct.IsCancellationRequested)
        {
            return new AiCallResult(false, "", 0, 0, null, $"{target.Model} timeout {IdleTimeout.TotalSeconds:0}s");
        }
        catch (Exception e) when (e is HttpRequestException or IOException)
        {
            logger.LogWarning("Gọi AI {Model} lỗi mạng: {Message}", target.Model, e.Message);
            return new AiCallResult(false, "", 0, 0, null, $"{target.Model} lỗi mạng: {e.Message}");
        }
    }

    public async Task<AiCallResult> GenerateImageAsync(AiTarget target, string prompt, CancellationToken ct)
    {
        using var limit = CancellationTokenSource.CreateLinkedTokenSource(ct);
        limit.CancelAfter(ImageTimeout);
        try
        {
            var body = new JsonObject { ["model"] = target.Model, ["prompt"] = Truncate(prompt.Trim(), 1000) };
            using var request = Post(target, "images/generations", body);
            using var response = await http.SendAsync(request, limit.Token);
            if (!response.IsSuccessStatusCode) return await HttpError(response, target, limit.Token);

            var json = JsonNode.Parse(await response.Content.ReadAsStringAsync(limit.Token));
            var url = json?["data"]?.AsArray().FirstOrDefault()?["url"]?.GetValue<string>() ?? "";
            return url.Length == 0
                ? new AiCallResult(false, "", 0, 0, 200, "Không nhận được ảnh")
                : new AiCallResult(true, url, 0, 0, 200, null);
        }
        catch (OperationCanceledException) when (!ct.IsCancellationRequested)
        {
            return new AiCallResult(false, "", 0, 0, null, $"{target.Model} timeout {ImageTimeout.TotalSeconds:0}s");
        }
        catch (Exception e) when (e is HttpRequestException or IOException or JsonException)
        {
            return new AiCallResult(false, "", 0, 0, null, $"{target.Model} lỗi: {e.Message}");
        }
    }

    private static JsonObject ChatBody(AiTarget target, AiChatCall call)
    {
        var messages = new JsonArray();
        if (!string.IsNullOrWhiteSpace(call.SystemPrompt))
            messages.Add(new JsonObject { ["role"] = "system", ["content"] = call.SystemPrompt });
        JsonNode content = call.ImageBase64 is { Length: > 0 } && call.ImageMimeType is { Length: > 0 }
            ? new JsonArray(
                new JsonObject { ["type"] = "text", ["text"] = call.UserPrompt },
                new JsonObject
                {
                    ["type"] = "image_url",
                    ["image_url"] = new JsonObject { ["url"] = $"data:{call.ImageMimeType};base64,{call.ImageBase64}" }
                })
            : JsonValue.Create(call.UserPrompt);
        messages.Add(new JsonObject { ["role"] = "user", ["content"] = content });

        var body = new JsonObject
        {
            ["model"] = target.Model,
            ["temperature"] = 0.2,
            ["max_tokens"] = call.MaxTokens,
            ["stream"] = true,
            ["stream_options"] = new JsonObject { ["include_usage"] = true },
            ["messages"] = messages,
        };
        // DeepSeek: tắt "suy nghĩ" (nhanh hơn ~28%, như app cũ)
        if (target.Provider == "deepseek") body["thinking"] = new JsonObject { ["type"] = "disabled" };
        return body;
    }

    private static HttpRequestMessage Post(AiTarget target, string path, JsonObject body) =>
        new(HttpMethod.Post, target.BaseUrl.TrimEnd('/') + "/" + path)
        {
            Headers = { Authorization = new AuthenticationHeaderValue("Bearer", target.ApiKey) },
            Content = new StringContent(body.ToJsonString(), Encoding.UTF8, "application/json"),
        };

    private async Task<AiCallResult> HttpError(HttpResponseMessage response, AiTarget target, CancellationToken ct)
    {
        var status = (int)response.StatusCode;
        var text = Truncate(await response.Content.ReadAsStringAsync(ct), 300);
        logger.LogWarning("AI {Model} lỗi HTTP {Status}: {Body}", target.Model, status, text);
        return new AiCallResult(false, "", 0, 0, status, $"HTTP {status}: {text}");
    }

    private static string CleanJsonFence(string raw)
    {
        var s = raw.Trim();
        foreach (var p in new[] { "```json", "```JSON", "```" })
            if (s.StartsWith(p, StringComparison.Ordinal)) { s = s[p.Length..]; break; }
        if (s.EndsWith("```", StringComparison.Ordinal)) s = s[..^3];
        return s.Trim();
    }

    private static string Truncate(string s, int max) => s.Length <= max ? s : s[..max];
}
