namespace Server_Web_Ai_Study_Mentor.DTOs.Sync;

/// <summary><c>data</c> của response <c>POST /sync/push</c> — 1 kết quả / mục, cùng thứ tự gửi.</summary>
public record SyncPushResultDto(List<SyncChangeResultDto> Results);
