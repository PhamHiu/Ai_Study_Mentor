using System.Text;
using System.Text.Encodings.Web;
using System.Text.Json;
using Microsoft.AspNetCore.Http.Features;
using Server_Web_Ai_Study_Mentor.DTOs.Ai;
using Server_Web_Ai_Study_Mentor.DTOs.Common;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>
/// Ghi sự kiện của <c>POST /ai/chat</c> ra Server-Sent Events: <c>event: &lt;tên&gt;\ndata: &lt;JSON&gt;\n\n</c>, flush từng sự kiện.
/// Lần ghi đầu mới đặt header (trước đó service còn ném <c>AppException</c> ⇒ trả JSON lỗi bình thường).
/// </summary>
public class SseStreamWriter(HttpResponse response) : IAiStreamWriter
{
    /// <summary>camelCase như API; giữ nguyên chữ tiếng Việt (SSE không nhúng vào HTML).</summary>
    private static readonly JsonSerializerOptions Json = new(JsonSerializerDefaults.Web) { Encoder = JavaScriptEncoder.UnsafeRelaxedJsonEscaping };
    private bool _started;

    public Task DeltaAsync(string text) => WriteAsync("delta", new AiDeltaDto(text));
    public Task RestartAsync() => WriteAsync("restart", new { });
    public Task DoneAsync(AiChatDoneDto done) => WriteAsync("done", done);
    public Task ErrorAsync(string code, string message) => WriteAsync("error", ApiResponse<object>.Fail(message, code));

    private async Task WriteAsync<T>(string name, T data)
    {
        if (!_started)
        {
            _started = true;
            response.ContentType = "text/event-stream; charset=utf-8";
            response.Headers.CacheControl = "no-cache";
            response.Headers["X-Accel-Buffering"] = "no";   // proxy (nginx / tunnel) không gom đệm
            response.HttpContext.Features.Get<IHttpResponseBodyFeature>()?.DisableBuffering();
        }
        await response.WriteAsync($"event: {name}\ndata: {JsonSerializer.Serialize(data, Json)}\n\n", Encoding.UTF8);
        await response.Body.FlushAsync();
    }
}
