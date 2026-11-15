using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Authorization.Policy;
using Server_Web_Ai_Study_Mentor.DTOs.Common;

namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>
/// 403 ở <c>/api/*</c> ⇒ trả body <see cref="ApiResponse{T}"/> để app đọc <c>errorCode</c> (05 Mục 5.1):
/// <c>status = locked</c> ⇒ <c>ACCOUNT_LOCKED</c>, còn lại (chưa có dòng users…) ⇒ <c>FORBIDDEN</c>.
/// 401 và trang Web Admin giữ xử lý mặc định.
/// </summary>
public class ApiAuthorizationResultHandler : IAuthorizationMiddlewareResultHandler
{
    private readonly AuthorizationMiddlewareResultHandler _default = new();

    public async Task HandleAsync(RequestDelegate next, HttpContext context, AuthorizationPolicy policy, PolicyAuthorizationResult result)
    {
        if (result.Forbidden && context.Request.Path.StartsWithSegments("/api"))
        {
            var locked = context.User.HasClaim(AppConstants.Claims.Status, AppConstants.UserStatus.Locked);
            var body = locked
                ? ApiResponse<object>.Fail("Tài khoản đã bị khóa", AppConstants.ErrorCodes.AccountLocked)
                : ApiResponse<object>.Fail("Không có quyền truy cập", AppConstants.ErrorCodes.Forbidden);
            context.Response.StatusCode = StatusCodes.Status403Forbidden;
            await context.Response.WriteAsJsonAsync(body);
            return;
        }
        await _default.HandleAsync(next, context, policy, result);
    }
}
