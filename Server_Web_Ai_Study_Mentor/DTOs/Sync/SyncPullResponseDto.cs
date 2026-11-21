namespace Server_Web_Ai_Study_Mentor.DTOs.Sync;

/// <summary><c>data</c> của response <c>GET /sync/pull</c>. <c>HasMore</c> ⇒ app gọi tiếp với <c>after = NextAfter</c>.</summary>
public record SyncPullResponseDto(List<SyncItemDto> Items, long NextAfter, bool HasMore);
