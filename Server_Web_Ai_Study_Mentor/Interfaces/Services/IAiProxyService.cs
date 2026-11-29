using Server_Web_Ai_Study_Mentor.DTOs.Ai;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Services;

/// <summary>
/// Nơi nhận các sự kiện stream của <c>POST /ai/chat</c> (controller ghi ra SSE). Lần gọi đầu tiên mở luồng SSE ⇒
/// từ đó lỗi chỉ báo qua <see cref="ErrorAsync"/>, không ném.
/// </summary>
public interface IAiStreamWriter
{
    Task DeltaAsync(string text);
    /// <summary>Đổi sang model khác sau khi đã gửi chữ ⇒ app xóa chữ dở.</summary>
    Task RestartAsync();
    Task DoneAsync(AiChatDoneDto done);
    Task ErrorAsync(string code, string message);
}

/// <summary>AI qua server: app gửi prompt, server cầm khóa + chọn model + dự phòng + quota + ghi log.</summary>
public interface IAiProxyService
{
    /// <summary>
    /// Lỗi kiểm tra (400), quota (429), chưa cấu hình khóa (503) ⇒ ném <c>AppException</c> TRƯỚC khi gọi
    /// <paramref name="writer"/>. Sau đó mọi kết quả đi qua <paramref name="writer"/> (không ném, trừ khi app hủy request).
    /// </summary>
    Task ChatAsync(long userId, AiChatRequestDto request, IAiStreamWriter writer, CancellationToken ct);

    /// <summary>Tạo ảnh minh họa; lỗi ⇒ <c>AppException</c> (400 / 503).</summary>
    Task<AiImageResultDto> ImageAsync(long userId, AiImageRequestDto request, CancellationToken ct);
}
