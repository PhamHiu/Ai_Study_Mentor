namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>Bảng <c>questions</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 7); chỉ có <c>uid</c>, đi trong gói <c>game</c>.</summary>
public class Question
{
    public long QuestionId { get; set; }
    public long QuizId { get; set; }
    public Guid Uid { get; set; }
    public string QuestionText { get; set; } = null!;
    /// <summary>MULTIPLE_CHOICE | FILL_BLANK | SHORT_ANSWER.</summary>
    public string QuestionType { get; set; } = null!;
    public string? OptionA { get; set; }
    public string? OptionB { get; set; }
    public string? OptionC { get; set; }
    public string? OptionD { get; set; }
    public string CorrectAnswer { get; set; } = null!;
    /// <summary>jsonb — mảng đáp án chấp nhận thêm.</summary>
    public string AcceptedAnswers { get; set; } = "[]";
    public string? Explanation { get; set; }
    /// <summary>EASY | MEDIUM | HARD.</summary>
    public string DifficultyQuestions { get; set; } = null!;
    public decimal Points { get; set; }
    public int Position { get; set; }
}
