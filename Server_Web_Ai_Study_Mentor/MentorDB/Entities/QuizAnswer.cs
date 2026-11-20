namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>Bảng <c>quiz_answers</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 9): đi kèm gói <c>attempt</c>, không có cột đồng bộ.</summary>
public class QuizAnswer
{
    public long AnswerId { get; set; }
    public long AttemptId { get; set; }
    public long QuestionId { get; set; }
    public string? SelectedAnswer { get; set; }
    public bool IsCorrect { get; set; }
    public decimal PointsEarned { get; set; }
    /// <summary>Người dùng tích "cần ôn lại" — sửa ⇒ tăng version của attempt (D4).</summary>
    public bool NeedRemember { get; set; }
}
