using Microsoft.AspNetCore.Mvc;
using Server_Web_Ai_Study_Mentor.DTOs.Common;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Controllers.Api;

/// <summary><c>POST /api/v1/sync/push</c> (11 Mục 2.6): HTTP 200 kể cả khi có mục lỗi; khung sai ⇒ 400. Pull thêm ở S5.</summary>
[Route("api/v1/sync")]
public class SyncApiController(ISyncService syncService) : ApiBaseController
{
    [HttpPost("push")]
    public async Task<ActionResult<ApiResponse<SyncPushResultDto>>> Push(SyncPushRequestDto request, CancellationToken ct) =>
        ApiResponse<SyncPushResultDto>.Ok(await syncService.PushAsync(CurrentUserId, request, ct));
}
