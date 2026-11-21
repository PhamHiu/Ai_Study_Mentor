namespace Server_Web_Ai_Study_Mentor.DTOs.Gamification;

/// <summary>
/// <c>data</c> của <c>GET /leaderboard</c> (05 Mục 5.8) — khớp app <c>dto/gamification/LeaderboardDto.kt</c>.
/// Tuần [<c>WeekStart</c>, <c>WeekEnd</c>) ISO 8601 UTC; <c>Entries</c> tối đa 50; <c>MyEntry</c> null khi user chưa có hạng.
/// </summary>
public record LeaderboardDto(string WeekStart, string WeekEnd, List<LeaderboardEntryDto> Entries, LeaderboardEntryDto? MyEntry);

/// <summary>1 dòng bảng xếp hạng — khớp app <c>LeaderboardDto.EntryDto</c>. <c>Rank</c> bắt đầu từ 1.</summary>
public record LeaderboardEntryDto(string UserUid, string? DisplayName, string? UrlAvt, int Rank, long WeeklyXp, int Level);
