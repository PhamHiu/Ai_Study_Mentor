using Microsoft.AspNetCore.Mvc;
using Microsoft.AspNetCore.RateLimiting;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.DTOs.Common;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Controllers.Api;

/// <summary>
/// <c>POST /api/v1/sync/push</c> (HTTP 200 kể cả khi có mục lỗi; khung sai ⇒ 400) ·
/// <c>GET /api/v1/sync/pull?entity=&amp;after=&amp;limit=</c> (11 Mục 2.6).
/// </summary>
[Route("api/v1/sync")]
[EnableRateLimiting(RateLimitSetup.SyncPolicy)] // D7d: 60 request / phút / user ⇒ 429
public class SyncApiController(ISyncService syncService) : ApiBaseController
{
    [HttpPost("push")]
    public async Task<ActionResult<ApiResponse<SyncPushResultDto>>> Push(SyncPushRequestDto request, CancellationToken ct) =>
        ApiResponse<SyncPushResultDto>.Ok(await syncService.PushAsync(CurrentUserId, request, ct));

    [HttpGet("pull")]
    public async Task<ActionResult<ApiResponse<SyncPullResponseDto>>> Pull(
        [FromQuery] string? entity, [FromQuery] long after = 0, [FromQuery] int? limit = null, CancellationToken ct = default) =>
        ApiResponse<SyncPullResponseDto>.Ok(await syncService.PullAsync(CurrentUserId, entity, after, limit, ct));
}
