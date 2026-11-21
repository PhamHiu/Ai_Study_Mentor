using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Repositories;

/// <summary>Quiz cha của 1 lượt làm: chủ, tổng điểm, game chứa nó đã xóa chưa.</summary>
public record QuizInfo(long QuizId, long UserId, decimal TotalPoints, bool GameDeleted);

/// <summary>
/// Truy vấn riêng của game / lượt làm khi nhận push. <c>quizzes</c>, <c>questions</c>, <c>quiz_answers</c> là bảng con
/// (không có cột đồng bộ) — đi kèm <c>game</c> / <c>attempt</c>.
/// </summary>
public interface IGameRepository
{
    /// <summary>Có <c>uid</c> nào đã nằm trong <c>quizzes</c> (của bất kỳ game nào).</summary>
    Task<bool> AnyQuizUidExistsAsync(IReadOnlyCollection<Guid> uids, CancellationToken ct = default);

    Task<bool> AnyQuestionUidExistsAsync(IReadOnlyCollection<Guid> uids, CancellationToken ct = default);

    void AddQuizzes(IEnumerable<Quiz> quizzes);

    void AddQuestions(IEnumerable<Question> questions);

    /// <summary>Xóa mềm mọi lượt làm chưa xóa của các quiz thuộc game (D5) — chạy ngay.</summary>
    Task SoftDeleteAttemptsOfGameAsync(long gameId, CancellationToken ct = default);

    Task<QuizInfo?> GetQuizAsync(Guid quizUid, CancellationToken ct = default);

    /// <summary>Câu hỏi của quiz: <c>uid</c> ⇒ (<c>question_id</c>, điểm tối đa).</summary>
    Task<Dictionary<Guid, (long QuestionId, decimal Points)>> GetQuestionsAsync(long quizId, CancellationToken ct = default);

    /// <summary>User đã có lượt làm cùng <c>request_id</c> (UNIQUE <c>user_id, request_id</c>).</summary>
    Task<bool> AttemptRequestIdExistsAsync(long userId, Guid requestId, CancellationToken ct = default);

    /// <summary>Xóa thật mọi câu trả lời của lượt làm (để thay bằng bản mới) — chạy ngay.</summary>
    Task DeleteAnswersAsync(long attemptId, CancellationToken ct = default);

    void AddAnswers(IEnumerable<QuizAnswer> answers);
}
