using Microsoft.AspNetCore.Mvc;
using Server_Web_Ai_Study_Mentor.DTOs.Common;
using Server_Web_Ai_Study_Mentor.DTOs.Config;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Controllers.Api;

/// <summary><c>GET /api/v1/config?version=</c> (05 Mục 5.7): cấu hình (nếu đã đổi) + <c>latestSeq</c> của user.</summary>
[Route("api/v1/config")]
public class ConfigApiController(ISettingService settingService) : ApiBaseController
{
    [HttpGet]
    public async Task<ActionResult<ApiResponse<ConfigResponseDto>>> Get([FromQuery] long? version, CancellationToken ct) =>
        ApiResponse<ConfigResponseDto>.Ok(await settingService.GetConfigAsync(CurrentUserId, version, ct));
}
