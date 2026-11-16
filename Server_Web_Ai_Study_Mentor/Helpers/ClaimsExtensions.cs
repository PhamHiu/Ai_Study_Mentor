using System.Security.Claims;

namespace Server_Web_Ai_Study_Mentor.Helpers;

public static class ClaimsExtensions
{
    /// <summary><c>users.user_id</c> do <see cref="UserClaimsTransformation"/> gắn. Chỉ gọi sau policy <c>Student</c>/<c>Admin</c>.</summary>
    public static long GetUserId(this ClaimsPrincipal user) =>
        long.Parse(user.FindFirstValue(AppConstants.Claims.UserId)
                   ?? throw new InvalidOperationException("Thiếu claim user_id — endpoint chưa gắn policy?"));
}
