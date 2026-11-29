namespace Server_Web_Ai_Study_Mentor.Interfaces.Integrations;

/// <summary>1 vị trí AI đã ghép đủ: <c>app_settings</c> (provider, model) + <c>ai_models</c> (base_url, khóa ĐÃ giải mã).</summary>
public record AiTarget(string Provider, string Model, string BaseUrl, string ApiKey);

/// <summary>Nội dung 1 lần gọi chat. Ảnh (nếu có) gửi dạng data URI.</summary>
public record AiChatCall(string SystemPrompt, string UserPrompt, string? ImageMimeType, string? ImageBase64, int MaxTokens);

/// <summary>
/// Kết quả 1 lần gọi — KHÔNG ném lỗi API / mạng / timeout (chỉ ném khi chính request của app bị hủy).
/// <c>Text</c>: toàn văn chat (đã bỏ rào <c>```json</c>) hoặc URL ảnh. <c>HttpStatus</c> null ⇒ lỗi mạng / timeout.
/// </summary>
public record AiCallResult(bool Success, string Text, int InputTokens, int OutputTokens, int? HttpStatus, string? Error);

/// <summary>Gọi nhà cung cấp AI chuẩn OpenAI (hiện: Vilao). Chỉ Service gọi (luật L3).</summary>
public interface IAiClient
{
    /// <summary><c>POST &lt;base&gt;/chat/completions</c> luôn stream; mỗi đoạn chữ gọi <paramref name="onDelta"/>.</summary>
    Task<AiCallResult> StreamChatAsync(AiTarget target, AiChatCall call, Func<string, Task> onDelta, CancellationToken ct);

    /// <summary><c>POST &lt;base&gt;/images/generations</c> ⇒ <c>data[0].url</c>.</summary>
    Task<AiCallResult> GenerateImageAsync(AiTarget target, string prompt, CancellationToken ct);
}
