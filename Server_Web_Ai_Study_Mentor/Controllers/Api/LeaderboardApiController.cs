using Microsoft.AspNetCore.Mvc;
using Server_Web_Ai_Study_Mentor.DTOs.Common;
using Server_Web_Ai_Study_Mentor.DTOs.Gamification;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Controllers.Api;

/// <summary><c>GET /api/v1/leaderboard</c> (05 Mục 5.8): top 50 tuần + hạng của tôi. Chỉ đọc; app không lưu Room.</summary>
[Route("api/v1/leaderboard")]
public class LeaderboardApiController(IGamificationService gamificationService) : ApiBaseController
{
    [HttpGet]
    public async Task<ActionResult<ApiResponse<LeaderboardDto>>> Get(CancellationToken ct) =>
        ApiResponse<LeaderboardDto>.Ok(await gamificationService.GetLeaderboardAsync(CurrentUserId, ct));
}
