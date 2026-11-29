using Server_Web_Ai_Study_Mentor.DTOs.Records;

namespace Server_Web_Ai_Study_Mentor.DTOs.Ai;

// AI qua server — khớp app dto/ai/AiProxyDtos.kt (test hợp đồng S2-M6). Field bắt buộc đứng trước (C#), thứ tự không ảnh hưởng JSON.

/// <summary>
/// Body <c>POST /api/v1/ai/chat</c>. Prompt do app dựng; server tự chọn model / khóa theo vị trí AI (app không chọn được).
/// </summary>
public record AiChatRequestDto(
    /// <summary>1 trong <c>AppConstants.AiFeature.Chatable</c>.</summary>
    string Feature,
    string UserPrompt,
    string SystemPrompt = "",
    /// <summary>Chỉ <c>image/*</c> (app tự đổi PDF sang ảnh trang 1).</summary>
    string? AttachmentMimeType = null,
    string? AttachmentBase64 = null,
    /// <summary>null ⇒ 2048; kẹp 1..4096.</summary>
    int? MaxOutputTokens = null,
    /// <summary>true ⇒ chỉ gọi vị trí dự phòng (parser của app báo câu trả lời trước sai cấu trúc).</summary>
    bool PreferFallback = false,
    /// <summary>Các lô song song của 1 lần sinh câu hỏi dùng chung ⇒ 1 dòng log (cộng token) ⇒ 1 lượt quota.</summary>
    string? GroupUid = null);

/// <summary>Sự kiện SSE <c>delta</c>: 1 đoạn chữ mới.</summary>
public record AiDeltaDto(string Text);

/// <summary>Sự kiện SSE <c>done</c>: toàn văn + dòng log server đã ghi (app lưu vào Room đúng <c>uid</c>, không Outbox).</summary>
public record AiChatDoneDto(string Text, string UsageUid, AiUsageLogDto Usage);

/// <summary>Body <c>POST /api/v1/ai/image</c>.</summary>
public record AiImageRequestDto(string Prompt);

/// <summary>Kết quả <c>POST /api/v1/ai/image</c>: URL ảnh (Coil tải thẳng) + log server đã ghi.</summary>
public record AiImageResultDto(string Url, string UsageUid, AiUsageLogDto Usage);
