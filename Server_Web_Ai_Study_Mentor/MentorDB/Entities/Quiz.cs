namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>Bảng <c>quizzes</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 6): 1 màn của game; chỉ có <c>uid</c>, đi trong gói <c>game</c>.</summary>
public class Quiz
{
    public long QuizId { get; set; }
    public long UserId { get; set; }
    public long GameId { get; set; }
    public Guid Uid { get; set; }
    public string? Title { get; set; }
    public decimal TotalPoints { get; set; }
    /// <summary>Có giá trị ⇒ bài có giờ (EXAM).</summary>
    public int? TimeLimitMinutes { get; set; }
    /// <summary>EASY | MEDIUM | HARD | MIXED.</summary>
    public string DifficultyQuizzes { get; set; } = null!;
    public int XpReward { get; set; }
    public DateTime CreatedAt { get; set; }
}
