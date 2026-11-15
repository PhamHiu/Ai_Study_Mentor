using System.Security.Claims;
using Microsoft.AspNetCore.Authentication;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>
/// JWT Supabase: <c>sub</c> ⇒ tra <c>users</c> ⇒ thêm claim <c>user_id</c>, role, <c>status</c> (05 Mục 8).
/// Role của hệ thống gắn vào <see cref="ClaimTypes.Role"/> — KHÔNG dùng claim <c>role</c> vì JWT Supabase
/// đã có sẵn <c>role = "authenticated"</c>.
/// Chưa có dòng <c>users</c> (trigger chưa chạy) ⇒ không thêm gì ⇒ policy trả 403 <c>FORBIDDEN</c>.
/// </summary>
public class UserClaimsTransformation(IAuthService authService) : IClaimsTransformation
{
    public async Task<ClaimsPrincipal> TransformAsync(ClaimsPrincipal principal)
    {
        // Có thể bị gọi nhiều lần trong 1 request; chỉ xử lý principal từ JWT (có "sub").
        if (principal.HasClaim(c => c.Type == AppConstants.Claims.UserId)) return principal;
        if (!Guid.TryParse(principal.FindFirstValue("sub"), out var authUserId)) return principal;

        var user = await authService.FindByAuthUserIdAsync(authUserId);
        if (user is null) return principal;

        var clone = principal.Clone();
        ((ClaimsIdentity)clone.Identity!).AddClaims(
        [
            new Claim(AppConstants.Claims.UserId, user.UserId.ToString()),
            new Claim(ClaimTypes.Role, user.Role),
            new Claim(AppConstants.Claims.Status, user.Status),
        ]);
        return clone;
    }
}
