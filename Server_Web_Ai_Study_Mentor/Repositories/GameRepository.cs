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

    public async Task<GameDetails> GetGameDetailsAsync(IReadOnlyCollection<Game> games, CancellationToken ct = default)
    {
        var gameIds = games.Select(g => g.GameId).ToList();
        var conversationIds = games.Where(g => g.ConversationId != null).Select(g => g.ConversationId!.Value).Distinct().ToList();
        // Hội thoại đã xóa mềm ⇒ coi như không có cha (null) — trả uid đã xóa thì app chờ cha mãi, dừng pull game
        var conversationUids = await db.Conversations.AsNoTracking().Where(c => conversationIds.Contains(c.ConversationId) && !c.IsDeleted)
            .ToDictionaryAsync(c => c.ConversationId, c => c.Uid, ct);
        var quizzes = await db.Quizzes.AsNoTracking().Where(q => gameIds.Contains(q.GameId))
            .OrderBy(q => q.QuizId).ToListAsync(ct);
        var quizIds = quizzes.Select(q => q.QuizId).ToList();
        var questions = await db.Questions.AsNoTracking().Where(q => quizIds.Contains(q.QuizId))
            .OrderBy(q => q.Position).ThenBy(q => q.QuestionId).ToListAsync(ct);
        return new GameDetails(conversationUids, quizzes, questions);
    }

    public async Task<AttemptDetails> GetAttemptDetailsAsync(IReadOnlyCollection<QuizAttempt> attempts, CancellationToken ct = default)
    {
        var attemptIds = attempts.Select(a => a.AttemptId).ToList();
        var quizIds = attempts.Select(a => a.QuizId).Distinct().ToList();
        var quizUids = await db.Quizzes.AsNoTracking().Where(q => quizIds.Contains(q.QuizId))
            .ToDictionaryAsync(q => q.QuizId, q => q.Uid, ct);
        var answers = await (from a in db.QuizAnswers.AsNoTracking()
                             join q in db.Questions on a.QuestionId equals q.QuestionId
                             where attemptIds.Contains(a.AttemptId)
                             orderby q.Position, a.AnswerId
                             select new AnswerRow(a, q.Uid)).ToListAsync(ct);
        return new AttemptDetails(quizUids, answers);
    }
}
