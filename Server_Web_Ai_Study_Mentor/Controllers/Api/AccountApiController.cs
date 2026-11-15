using Microsoft.AspNetCore.Mvc;
using Server_Web_Ai_Study_Mentor.DTOs.Account;
using Server_Web_Ai_Study_Mentor.DTOs.Common;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Controllers.Api;

/// <summary><c>PUT /api/v1/me/fcm-token</c> (05 Mục 5.8). Khớp <c>AccountApi</c> của app.</summary>
[Route("api/v1/me")]
public class AccountApiController(IAccountService accountService) : ApiBaseController
{
    [HttpPut("fcm-token")]
    public async Task<ActionResult<ApiResponse<object>>> UpdateFcmToken(UpdateFcmTokenRequestDto request, CancellationToken ct)
    {
        await accountService.UpdateFcmTokenAsync(CurrentUserId, request.FcmToken, ct);
        return ApiResponse<object>.Ok(null);
    }
}
