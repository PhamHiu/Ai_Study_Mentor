namespace Server_Web_Ai_Study_Mentor.DTOs.Records;

/// <summary>
/// <c>data</c> của loại <c>game</c> — trọn gói game + quiz + câu hỏi (05 Mục 5.3, S0.2), khớp app <c>dto/record/GameBundleDto.kt</c>.
/// Không sửa sau khi tạo (chỉ xóa). Số thực app <c>Double</c> ⇔ <c>decimal</c> (cột <c>numeric</c>).
/// Field bắt buộc đứng trước, field có default / nullable đứng sau (C# bắt buộc) — thứ tự không ảnh hưởng JSON.
/// </summary>
public record GameBundleDto(
    string GameMode,
    string CreatedAt,
    List<GameBundleDto.QuizDto> Quizzes,
    string? ConversationUid = null,
    string? Topic = null)
{
    public record QuizDto(
        string Uid,
        decimal TotalPoints,
        string DifficultyQuizzes,
        int XpReward,
        string CreatedAt,
        List<QuestionDto> Questions,
        string? Title = null,
        int? TimeLimitMinutes = null);

    public record QuestionDto(
        string Uid,
        string QuestionText,
        string QuestionType,
        string CorrectAnswer,
        string DifficultyQuestions,
        decimal Points,
        int Position,
        string? OptionA = null,
        string? OptionB = null,
        string? OptionC = null,
        string? OptionD = null,
        List<string>? AcceptedAnswers = null,
        string? Explanation = null)
    {
        /// <summary>App không gửi khi rỗng (J1) ⇒ thiếu / null = rỗng.</summary>
        public List<string> AcceptedAnswers { get; init; } = AcceptedAnswers ?? [];
    }
}
