using Microsoft.AspNetCore.Mvc;
using Microsoft.AspNetCore.RateLimiting;
using Server_Web_Ai_Study_Mentor.DTOs.Ai;
using Server_Web_Ai_Study_Mentor.DTOs.Common;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Controllers.Api;

/// <summary>
/// AI qua server (document/project_structure/12): app gửi prompt, server cầm khóa + chọn model + quota + ghi log.
/// <c>POST /api/v1/ai/chat</c> trả SSE (<c>delta</c> / <c>restart</c> / <c>done</c> / <c>error</c>);
/// lỗi trước khi stream (400 / 429 / 503) trả <c>ApiResponse</c> JSON như các API khác.
/// </summary>
[Route("api/v1/ai")]
[EnableRateLimiting(RateLimitSetup.AiPolicy)]
public class AiApiController(IAiProxyService ai) : ApiBaseController
{
    /// <summary>Ảnh đính kèm (đã nén ≤ 1536 px) dạng base64 + prompt.</summary>
    public const long MaxChatBodyBytes = 12L * 1024 * 1024;

    [HttpPost("chat")]
    [RequestSizeLimit(MaxChatBodyBytes)]
    public Task Chat([FromBody] AiChatRequestDto request, CancellationToken ct) =>
        ai.ChatAsync(CurrentUserId, request, new SseStreamWriter(Response), ct);

    [HttpPost("image")]
    public async Task<ActionResult<ApiResponse<AiImageResultDto>>> Image([FromBody] AiImageRequestDto request, CancellationToken ct) =>
        ApiResponse<AiImageResultDto>.Ok(await ai.ImageAsync(CurrentUserId, request, ct));
}
