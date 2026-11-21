using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class GameRepository(MentorDbContext db) : IGameRepository
{
    public Task<bool> AnyQuizUidExistsAsync(IReadOnlyCollection<Guid> uids, CancellationToken ct = default) =>
        db.Quizzes.AnyAsync(q => uids.Contains(q.Uid), ct);

    public Task<bool> AnyQuestionUidExistsAsync(IReadOnlyCollection<Guid> uids, CancellationToken ct = default) =>
        db.Questions.AnyAsync(q => uids.Contains(q.Uid), ct);

    public void AddQuizzes(IEnumerable<Quiz> quizzes) => db.Quizzes.AddRange(quizzes);

    public void AddQuestions(IEnumerable<Question> questions) => db.Questions.AddRange(questions);

    public Task SoftDeleteAttemptsOfGameAsync(long gameId, CancellationToken ct = default) =>
        db.QuizAttempts
            .Where(a => !a.IsDeleted && db.Quizzes.Any(q => q.QuizId == a.QuizId && q.GameId == gameId))
            .ExecuteUpdateAsync(s => s
                .SetProperty(a => a.IsDeleted, true)
                .SetProperty(a => a.DeletedAt, DateTime.UtcNow), ct);

    public Task<QuizInfo?> GetQuizAsync(Guid quizUid, CancellationToken ct = default) =>
        (from q in db.Quizzes
         join g in db.Games on q.GameId equals g.GameId
         where q.Uid == quizUid
         select new QuizInfo(q.QuizId, q.UserId, q.TotalPoints, g.IsDeleted))
        .FirstOrDefaultAsync(ct);

    public async Task<Dictionary<Guid, (long QuestionId, decimal Points)>> GetQuestionsAsync(long quizId, CancellationToken ct = default) =>
        (await db.Questions.Where(q => q.QuizId == quizId).Select(q => new { q.Uid, q.QuestionId, q.Points }).ToListAsync(ct))
        .ToDictionary(q => q.Uid, q => (q.QuestionId, q.Points));

    public Task<bool> AttemptRequestIdExistsAsync(long userId, Guid requestId, CancellationToken ct = default) =>
        db.QuizAttempts.AnyAsync(a => a.UserId == userId && a.RequestId == requestId, ct);

    public Task DeleteAnswersAsync(long attemptId, CancellationToken ct = default) =>
        db.QuizAnswers.Where(a => a.AttemptId == attemptId).ExecuteDeleteAsync(ct);

    public void AddAnswers(IEnumerable<QuizAnswer> answers) => db.QuizAnswers.AddRange(answers);
}
