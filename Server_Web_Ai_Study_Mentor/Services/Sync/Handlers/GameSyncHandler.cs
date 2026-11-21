using System.Text.Json;
using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services.Sync.Handlers;

/// <summary>
/// <c>game</c> — 1 gói game + quizzes + questions, thêm trọn trong 1 transaction; chỉ thêm, không sửa (11 Mục 3.6).
/// <c>conversationUid</c> có mà chưa có ⇒ RETRY; hội thoại đã xóa ⇒ lưu <c>conversation_id = NULL</c>.
/// Xóa ⇒ xóa mềm game + mọi lượt làm của các quiz thuộc game (kế hoạch S4.4 #4).
/// </summary>
public class GameSyncHandler(
    ISyncRowRepository<Game> games,
    ISyncRowRepository<Conversation> conversations,
    IGameRepository gameData,
    IUnitOfWork unitOfWork) : ISyncHandler
{
    public const int TopicMaxLength = 255;
    public const int TitleMaxLength = 255;
    /// <summary>Giới hạn cột <c>numeric(7,2)</c> / <c>numeric(5,2)</c>.</summary>
    public const decimal TotalPointsMax = 99999.99m;
    public const decimal PointsMax = 999.99m;

    public string Entity => SyncEntity.Game;

    public async Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct = default)
    {
        var uid = Guid.Parse(change.Uid);
        var row = await games.GetByUidAsync(uid, ct);
        if (row != null && row.UserId != userId) throw SyncRules.Forbidden();

        if (change.Deleted)
        {
            if (row == null || row.IsDeleted) return SyncRules.Result(change, PushStatus.Ignored);
            games.SoftDelete(row, change.RowVersion);
            await gameData.SoftDeleteAttemptsOfGameAsync(row.GameId, ct);
            await unitOfWork.SaveChangesAsync(ct);
            return SyncRules.Result(change, PushStatus.Applied);
        }

        var dto = SyncData.Parse<GameBundleDto>(change.Data);
        var game = new Game
        {
            Uid = uid,
            UserId = userId,
            RowVersion = change.RowVersion,
            GameMode = SyncData.OneOf(dto.GameMode, "gameMode", GameMode.All),
            Topic = dto.Topic is null ? null : SyncData.Text(dto.Topic, "topic", TopicMaxLength, allowEmpty: true),
            CreatedAt = SyncData.Time(dto.CreatedAt, "createdAt"),
        };
        var quizzes = dto.Quizzes.Select(q => (Quiz: ToQuiz(q, userId), Questions: q.Questions.Select(ToQuestion).ToList())).ToList();

        if (row != null)
        {
            await games.TouchAsync(uid, ct); // game không sửa được ⇒ IGNORED + chạm (D1, D5)
            return SyncRules.Result(change, PushStatus.Ignored);
        }

        if (dto.ConversationUid is not null)
        {
            var conversation = await conversations.GetByUidAsync(SyncData.Uid(dto.ConversationUid, "conversationUid"), ct)
                               ?? throw SyncRules.ParentMissing();
            if (conversation.UserId != userId) throw SyncRules.Forbidden();
            game.ConversationId = conversation.IsDeleted ? null : conversation.ConversationId;
        }

        var quizUids = quizzes.Select(q => q.Quiz.Uid).ToList();
        var questionUids = quizzes.SelectMany(q => q.Questions).Select(q => q.Uid).ToList();
        if (quizUids.Distinct().Count() != quizUids.Count || questionUids.Distinct().Count() != questionUids.Count)
            throw SyncData.Invalid("uid quiz / câu hỏi trùng trong gói");
        if (await gameData.AnyQuizUidExistsAsync(quizUids, ct) || await gameData.AnyQuestionUidExistsAsync(questionUids, ct))
            throw SyncData.Invalid("uid quiz / câu hỏi đã có ở game khác");

        games.Add(game);
        await unitOfWork.SaveChangesAsync(ct);
        foreach (var (quiz, _) in quizzes) quiz.GameId = game.GameId;
        gameData.AddQuizzes(quizzes.Select(q => q.Quiz));
        await unitOfWork.SaveChangesAsync(ct);
        foreach (var (quiz, questions) in quizzes)
            foreach (var question in questions) question.QuizId = quiz.QuizId;
        gameData.AddQuestions(quizzes.SelectMany(q => q.Questions));
        await unitOfWork.SaveChangesAsync(ct);
        return SyncRules.Result(change, PushStatus.Applied);
    }

    private static Quiz ToQuiz(GameBundleDto.QuizDto q, long userId) => new()
    {
        Uid = SyncData.Uid(q.Uid, "quiz.uid"),
        UserId = userId,
        Title = q.Title is null ? null : SyncData.Text(q.Title, "quiz.title", TitleMaxLength, allowEmpty: true),
        TotalPoints = SyncData.Range(q.TotalPoints, "quiz.totalPoints", 0m, TotalPointsMax),
        TimeLimitMinutes = q.TimeLimitMinutes is { } t ? SyncData.Range(t, "quiz.timeLimitMinutes", 1, int.MaxValue) : null,
        DifficultyQuizzes = SyncData.OneOf(q.DifficultyQuizzes, "quiz.difficultyQuizzes", Difficulty.All),
        XpReward = SyncData.Range(q.XpReward, "quiz.xpReward", 0, int.MaxValue),
        CreatedAt = SyncData.Time(q.CreatedAt, "quiz.createdAt"),
    };

    private static Question ToQuestion(GameBundleDto.QuestionDto q) => new()
    {
        Uid = SyncData.Uid(q.Uid, "question.uid"),
        QuestionText = SyncData.Text(q.QuestionText, "question.questionText", int.MaxValue),
        QuestionType = SyncData.OneOf(q.QuestionType, "question.questionType", QuestionType.All),
        OptionA = q.OptionA,
        OptionB = q.OptionB,
        OptionC = q.OptionC,
        OptionD = q.OptionD,
        CorrectAnswer = SyncData.Text(q.CorrectAnswer, "question.correctAnswer", int.MaxValue),
        AcceptedAnswers = JsonSerializer.Serialize(q.AcceptedAnswers),
        Explanation = q.Explanation,
        DifficultyQuestions = SyncData.OneOf(q.DifficultyQuestions, "question.difficultyQuestions", Difficulty.All),
        Points = SyncData.Range(q.Points, "question.points", 0m, PointsMax),
        Position = SyncData.Range(q.Position, "question.position", 0, int.MaxValue),
    };

    /// <summary>Trả trọn gói (quizzes + questions theo <c>position</c>); hội thoại đã xóa / SET NULL ⇒ <c>conversationUid = null</c>.</summary>
    public async Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct = default)
    {
        var page = SyncPage<Game>.From(await games.GetPageAsync(g => g.UserId == userId, after, limit + 1, ct), limit);
        var d = await gameData.GetGameDetailsAsync(page.Rows.Where(g => !g.IsDeleted).ToList(), ct);
        var questionsByQuiz = d.Questions.ToLookup(q => q.QuizId);
        var quizzesByGame = d.Quizzes.ToLookup(q => q.GameId);
        return page.ToResponse(after, g => g.SyncSeq, rows => rows.Select(g => SyncRules.Item(g, () => new GameBundleDto(
            g.GameMode,
            SyncTime.Format(g.CreatedAt),
            quizzesByGame[g.GameId].Select(q => ToDto(q, questionsByQuiz[q.QuizId])).ToList(),
            g.ConversationId is { } cid && d.ConversationUids.TryGetValue(cid, out var cu) ? cu.ToString() : null,
            g.Topic))));
    }

    private static GameBundleDto.QuizDto ToDto(Quiz q, IEnumerable<Question> questions) => new(
        q.Uid.ToString(), q.TotalPoints, q.DifficultyQuizzes, q.XpReward, SyncTime.Format(q.CreatedAt),
        questions.Select(x => new GameBundleDto.QuestionDto(
            x.Uid.ToString(), x.QuestionText, x.QuestionType, x.CorrectAnswer, x.DifficultyQuestions, x.Points, x.Position,
            x.OptionA, x.OptionB, x.OptionC, x.OptionD, JsonSerializer.Deserialize<List<string>>(x.AcceptedAnswers) ?? [], x.Explanation)).ToList(),
        q.Title, q.TimeLimitMinutes);
}
