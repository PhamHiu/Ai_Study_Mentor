namespace Server_Web_Ai_Study_Mentor.DTOs.Admin;

/// <summary>1 dòng trong bảng danh sách người dùng (ADM02.01, ADM02.02). <c>AiQuestionsToday</c> = số lần hỏi AI (feature chat) trong ngày VN.</summary>
public record UserListItemDto(
    long UserId,
    string? Email,
    string? DisplayName,
    string? EducationLevel,
    int Level,
    long TotalXp,
    int AiQuestionsToday,
    DateTime UpdatedAt,
    string Status);

/// <summary>Chi tiết tài khoản + thống kê hoạt động (ADM02.03, ADM02.05).</summary>
public record UserDetailDto(
    long UserId,
    Guid AuthUserId,
    string? Email,
    string? DisplayName,
    string? EducationLevel,
    string? Subjects,
    string? ExplanationStyle,
    int Level,
    long TotalXp,
    int CurrentStreak,
    int LongestStreak,
    bool HasFcmToken,
    string Status,
    DateTime CreatedAt,
    DateTime UpdatedAt,
    int ConversationCount,
    int AiQuestionCount,
    int GameDoneCount,
    double? AccuracyPercent);
