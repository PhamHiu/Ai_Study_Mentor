namespace Server_Web_Ai_Study_Mentor.DTOs.Sync;

/// <summary>Kết quả 1 mục push. <c>Status</c> ∈ <c>AppConstants.PushStatus</c>; <c>ErrorCode</c> khi RETRY / REJECTED.</summary>
public record SyncChangeResultDto(string Entity, string Uid, string Status, string? ErrorCode = null);
