namespace Server_Web_Ai_Study_Mentor.DTOs.Records;

/// <summary>
/// <c>data</c> của loại <c>attempt</c> — lượt làm bài + câu trả lời (05 Mục 5.3, S0.2), khớp app <c>dto/record/AttemptDto.kt</c>.
/// App chỉ gửi khi <c>DONE</c>; <c>xp_earned</c> chỉ ở app, không gửi. <c>RequestId</c> = <c>uid</c>.
/// Field bắt buộc đứng trước, field có default / nullable đứng sau (C# bắt buộc) — thứ tự không ảnh hưởng JSON.
/// </summary>
public record AttemptDto(
    string QuizUid,
    string Status,
    string RequestId,
    string StartedAt,
    List<AttemptDto.AnswerDto> Answers,
    decimal? Score = null,
    bool IsXpRewarded = false,
    string? CompletedAt = null)
{
    public record AnswerDto(
        string QuestionUid,
        bool IsCorrect,
        decimal PointsEarned,
        string? SelectedAnswer = null,
        bool NeedRemember = false);
}
