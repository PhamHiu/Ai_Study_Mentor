using System.Threading.RateLimiting;

namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>
/// D7d (11 Mục 3.8): <c>/api/v1/sync/*</c> tối đa 60 request / phút / user (theo claim <c>user_id</c>) ⇒ 429.
/// App coi 429 như mất mạng (lượt sau thử lại). Tách riêng để test limiter không cần server HTTP.
/// </summary>
public static class RateLimitSetup
{
    public const string SyncPolicy = "sync";
    public const int SyncPermitPerMinute = 60;

    /// <summary>1 cửa sổ cố định / user; chưa có <c>user_id</c> (chưa xác thực) ⇒ chung 1 nhóm — policy Student sẽ trả 401 / 403.</summary>
    public static RateLimitPartition<string> SyncPartition(HttpContext context) =>
        RateLimitPartition.GetFixedWindowLimiter(
            context.User.FindFirst(AppConstants.Claims.UserId)?.Value ?? "anonymous",
            _ => new FixedWindowRateLimiterOptions
            {
                PermitLimit = SyncPermitPerMinute,
                Window = TimeSpan.FromMinutes(1),
                QueueLimit = 0,
            });

    /// <summary>Limiter giống policy <see cref="SyncPolicy"/> — để test.</summary>
    public static PartitionedRateLimiter<HttpContext> CreateSyncLimiter() => PartitionedRateLimiter.Create<HttpContext, string>(SyncPartition);

    /// <summary><c>/api/v1/ai/*</c>: 30 request / phút / user (1 lần sinh game = tới 6 lô song song + thử lại).</summary>
    public const string AiPolicy = "ai";
    public const int AiPermitPerMinute = 30;

    public static RateLimitPartition<string> AiPartition(HttpContext context) =>
        RateLimitPartition.GetFixedWindowLimiter(
            context.User.FindFirst(AppConstants.Claims.UserId)?.Value ?? "anonymous",
            _ => new FixedWindowRateLimiterOptions { PermitLimit = AiPermitPerMinute, Window = TimeSpan.FromMinutes(1), QueueLimit = 0 });

    /// <summary>Limiter giống policy <see cref="AiPolicy"/> — để test.</summary>
    public static PartitionedRateLimiter<HttpContext> CreateAiLimiter() => PartitionedRateLimiter.Create<HttpContext, string>(AiPartition);

    public static IServiceCollection AddSyncRateLimiter(this IServiceCollection services) =>
        services.AddRateLimiter(o =>
        {
            o.RejectionStatusCode = StatusCodes.Status429TooManyRequests;
            o.AddPolicy(SyncPolicy, SyncPartition);
            o.AddPolicy(AiPolicy, AiPartition);
        });
}
