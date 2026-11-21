namespace Server_Web_Ai_Study_Mentor.DTOs.Sync;

/// <summary>Body của <c>POST /sync/push</c> — tối đa 100 mục, cha trước con. Thiếu <c>changes</c> ⇒ null ⇒ 400.</summary>
public record SyncPushRequestDto(List<SyncChangeDto>? Changes);
