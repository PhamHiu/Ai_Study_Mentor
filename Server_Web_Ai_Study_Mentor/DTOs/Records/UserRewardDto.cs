namespace Server_Web_Ai_Study_Mentor.DTOs.Records;

/// <summary><c>data</c> của loại <c>user_reward</c> (05 Mục 5.3) — khớp app <c>dto/record/UserRewardDto.kt</c>. <c>Status</c>: unclaimed | claimed.</summary>
public record UserRewardDto(long RewardId, string Status, string UnlockedAt, string? ClaimedAt = null);
