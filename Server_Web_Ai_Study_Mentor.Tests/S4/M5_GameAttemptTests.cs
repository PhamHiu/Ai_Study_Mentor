using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S4;

/// <summary>
/// S4-M5 — <c>GameSyncHandler</c> (gói game + quizzes + questions) + <c>AttemptSyncHandler</c> (+ quiz_answers)
/// (kế hoạch S4.3, S4.4 #4–5; 11 Mục 3.1 D1, 3.5, 3.6 D4, 3.7 D5, 3.8 D7c).
/// </summary>
[Trait("Module", "S4-M5")]
[Trait("Task", "S4-M5-T1")]
public class M5_GameAttemptTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private SyncTestKit Kit => new(fx.Db);
    private const string G = C.SyncEntity.Game;
    private const string A = C.SyncEntity.Attempt;

    private static string Now(int addMinutes = 0) => DateTime.UtcNow.AddMinutes(addMinutes).ToString("O");

    /// <summary>Gói game dạng dictionary (khóa camelCase như app gửi) để test sửa từng field.</summary>
    private sealed class Bundle
    {
        public Dictionary<string, object?> Data { get; } = new();
        public List<Dictionary<string, object?>> Quizzes { get; } = [];
        public List<List<Dictionary<string, object?>>> Questions { get; } = [];

        public Guid QuizUid(int q) => Guid.Parse((string)Quizzes[q]["uid"]!);
        public Guid QuestionUid(int q, int i) => Guid.Parse((string)Questions[q][i]["uid"]!);

        public static Bundle Make(int quizzes = 2, int questions = 3, string? conversationUid = null)
        {
            var b = new Bundle();
            for (var q = 0; q < quizzes; q++)
            {
                var qs = Enumerable.Range(0, questions).Select(i => new Dictionary<string, object?>
                {
                    ["uid"] = Guid.NewGuid().ToString(), ["questionText"] = $"Câu {i + 1}", ["questionType"] = C.QuestionType.MultipleChoice,
                    ["correctAnswer"] = "A", ["difficultyQuestions"] = C.Difficulty.Easy, ["points"] = 5m, ["position"] = i,
                    ["optionA"] = "1", ["optionB"] = "2", ["acceptedAnswers"] = new[] { "A", "a" }, ["explanation"] = "vì…",
                }).ToList();
                b.Questions.Add(qs);
                b.Quizzes.Add(new Dictionary<string, object?>
                {
                    ["uid"] = Guid.NewGuid().ToString(), ["totalPoints"] = 5m * questions, ["difficultyQuizzes"] = C.Difficulty.Easy,
                    ["xpReward"] = 20, ["createdAt"] = Now(), ["title"] = $"Màn {q + 1}", ["timeLimitMinutes"] = 10, ["questions"] = qs,
                });
            }
            b.Data["gameMode"] = C.GameMode.Standard;
            b.Data["createdAt"] = Now();
            b.Data["topic"] = "Phương trình bậc 2";
            b.Data["quizzes"] = b.Quizzes;
            if (conversationUid != null) b.Data["conversationUid"] = conversationUid;
            return b;
        }
    }

    private static SyncChangeDto Game(Guid uid, Bundle b) => SyncTestKit.Change(G, uid, 1, b.Data);

    private static SyncChangeDto Attempt(Guid uid, Guid quizUid, IEnumerable<object> answers, long rv = 1, decimal? score = 10m,
        string status = C.AttemptStatus.Done, string? requestId = null) =>
        SyncTestKit.Change(A, uid, rv, new
        {
            quizUid = quizUid.ToString(), status, requestId = requestId ?? uid.ToString(), startedAt = Now(-10), completedAt = Now(),
            score, isXpRewarded = true, answers,
        });

    private static object Answer(Guid questionUid, decimal points = 5m, bool isCorrect = true, bool needRemember = false) =>
        new { questionUid = questionUid.ToString(), isCorrect, pointsEarned = points, selectedAnswer = "A", needRemember };

    private async Task<SyncChangeResultDto> PushOneAsync(long userId, SyncChangeDto change) =>
        Assert.Single((await Kit.PushAsync(userId, change)).Results);

    private static void AssertResult(SyncChangeResultDto r, string status, string? errorCode = null) =>
        Assert.Equal((status, errorCode), (r.Status, r.ErrorCode));

    private async Task<(int Games, int Quizzes, int Questions)> CountAsync(Guid gameUid, Bundle b)
    {
        await using var ctx = Kit.NewContext();
        var quizUids = b.Quizzes.Select(q => Guid.Parse((string)q["uid"]!)).ToList();
        var questionUids = b.Questions.SelectMany(l => l).Select(q => Guid.Parse((string)q["uid"]!)).ToList();
        return (await ctx.Games.CountAsync(g => g.Uid == gameUid),
            await ctx.Quizzes.CountAsync(q => quizUids.Contains(q.Uid)),
            await ctx.Questions.CountAsync(q => questionUids.Contains(q.Uid)));
    }

    /// <summary>Tạo 1 game (1 quiz × 2 câu, 5 điểm / câu) ⇒ (gói, uid quiz).</summary>
    private async Task<(Guid GameUid, Bundle Bundle)> SeedGameAsync(long userId)
    {
        var uid = Guid.NewGuid();
        var b = Bundle.Make(quizzes: 1, questions: 2);
        AssertResult(await PushOneAsync(userId, Game(uid, b)), C.PushStatus.Applied);
        return (uid, b);
    }

    private async Task<QuizAttempt?> AttemptAsync(Guid uid)
    {
        await using var ctx = Kit.NewContext();
        return await ctx.QuizAttempts.AsNoTracking().SingleOrDefaultAsync(x => x.Uid == uid);
    }

    private async Task<List<QuizAnswer>> AnswersAsync(long attemptId)
    {
        await using var ctx = Kit.NewContext();
        return await ctx.QuizAnswers.AsNoTracking().Where(x => x.AttemptId == attemptId).ToListAsync();
    }

    // ── Game ──

    [Fact]
    public async Task Game_GoiDu_Applied()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        var b = Bundle.Make();

        AssertResult(await PushOneAsync(u, Game(uid, b)), C.PushStatus.Applied);

        Assert.Equal((1, 2, 6), await CountAsync(uid, b));
        await using var ctx = Kit.NewContext();
        var game = await ctx.Games.SingleAsync(g => g.Uid == uid);
        Assert.Equal((u, C.GameMode.Standard, "Phương trình bậc 2", (long?)null), (game.UserId, game.GameMode, game.Topic, game.ConversationId));
        var quiz = await ctx.Quizzes.SingleAsync(q => q.Uid == b.QuizUid(0));
        Assert.Equal((u, game.GameId, 15m, 20, 10), (quiz.UserId, quiz.GameId, quiz.TotalPoints, quiz.XpReward, quiz.TimeLimitMinutes));
        var question = await ctx.Questions.SingleAsync(q => q.Uid == b.QuestionUid(0, 1));
        Assert.Equal((quiz.QuizId, "Câu 2", 5m, 1), (question.QuizId, question.QuestionText, question.Points, question.Position));
        Assert.Equal("""["A","a"]""", question.AcceptedAnswers.Replace(" ", ""));
    }

    [Fact]
    public async Task Game_1CauSai_KhongCoDongNao()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        var b = Bundle.Make();
        b.Questions[1][2]["questionType"] = "ESSAY";

        AssertResult(await PushOneAsync(u, Game(uid, b)), C.PushStatus.Rejected, C.ErrorCodes.Validation);

        Assert.Equal((0, 0, 0), await CountAsync(uid, b)); // cả gói hoặc không gì
    }

    [Fact]
    public async Task Game_UidQuizHoacCauDaOGameKhac_Rejected()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var first = Bundle.Make(quizzes: 1, questions: 1);
        await PushOneAsync(u, Game(Guid.NewGuid(), first));

        var reuseQuiz = Bundle.Make(quizzes: 1, questions: 1);
        reuseQuiz.Quizzes[0]["uid"] = first.QuizUid(0).ToString();
        var reuseQuestion = Bundle.Make(quizzes: 1, questions: 1);
        reuseQuestion.Questions[0][0]["uid"] = first.QuestionUid(0, 0).ToString();

        var g1 = Guid.NewGuid();
        var g2 = Guid.NewGuid();
        AssertResult(await PushOneAsync(u, Game(g1, reuseQuiz)), C.PushStatus.Rejected, C.ErrorCodes.Validation);
        AssertResult(await PushOneAsync(u, Game(g2, reuseQuestion)), C.PushStatus.Rejected, C.ErrorCodes.Validation);
        Assert.Equal(0, (await CountAsync(g1, reuseQuiz)).Games + (await CountAsync(g2, reuseQuestion)).Games);
    }

    [Fact]
    public async Task Game_UidTrungTrongGoi_Rejected()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var b = Bundle.Make(quizzes: 1, questions: 2);
        b.Questions[0][1]["uid"] = b.Questions[0][0]["uid"];

        AssertResult(await PushOneAsync(u, Game(Guid.NewGuid(), b)), C.PushStatus.Rejected, C.ErrorCodes.Validation);
    }

    [Fact]
    public async Task Game_DaCo_Ignored_KhongSua()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (uid, b) = await SeedGameAsync(u);
        b.Data["topic"] = "Đổi chủ đề";

        AssertResult(await PushOneAsync(u, Game(uid, b)), C.PushStatus.Ignored);

        await using var ctx = Kit.NewContext();
        Assert.Equal("Phương trình bậc 2", (await ctx.Games.SingleAsync(g => g.Uid == uid)).Topic);
        Assert.Equal((1, 1, 2), await CountAsync(uid, b));
    }

    [Fact]
    public async Task Game_UidCuaUserKhac_Forbidden()
    {
        var (a, _) = await Kit.CreateUserAsync();
        var (b, _) = await Kit.CreateUserAsync();
        var (uid, bundle) = await SeedGameAsync(a);

        AssertResult(await PushOneAsync(b, Game(uid, bundle)), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);
        AssertResult(await PushOneAsync(b, SyncTestKit.Delete(G, uid, 2)), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);
    }

    [Fact]
    public async Task Game_Conversation_ChuaCo_Retry_NguoiKhac_Forbidden_DaXoa_LuuNull()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (other, _) = await Kit.CreateUserAsync();
        var conversation = new { createdAt = Now(), updatedAt = Now() };
        var mine = Guid.NewGuid();
        var deleted = Guid.NewGuid();
        var foreign = Guid.NewGuid();
        await Kit.PushAsync(u, SyncTestKit.Change(C.SyncEntity.Conversation, mine, 1, conversation),
            SyncTestKit.Change(C.SyncEntity.Conversation, deleted, 1, conversation), SyncTestKit.Delete(C.SyncEntity.Conversation, deleted, 2));
        await PushOneAsync(other, SyncTestKit.Change(C.SyncEntity.Conversation, foreign, 1, conversation));

        var missing = Guid.NewGuid();
        AssertResult(await PushOneAsync(u, Game(missing, Bundle.Make(1, 1, Guid.NewGuid().ToString()))), C.PushStatus.Retry, C.ErrorCodes.ParentMissing);
        AssertResult(await PushOneAsync(u, Game(Guid.NewGuid(), Bundle.Make(1, 1, foreign.ToString()))), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);
        var onDeleted = Guid.NewGuid();
        AssertResult(await PushOneAsync(u, Game(onDeleted, Bundle.Make(1, 1, deleted.ToString()))), C.PushStatus.Applied);
        var onMine = Guid.NewGuid();
        AssertResult(await PushOneAsync(u, Game(onMine, Bundle.Make(1, 1, mine.ToString()))), C.PushStatus.Applied);

        await using var ctx = Kit.NewContext();
        Assert.Null((await ctx.Games.SingleAsync(g => g.Uid == onDeleted)).ConversationId); // hội thoại đã xóa ⇒ NULL
        Assert.Equal((await ctx.Conversations.SingleAsync(x => x.Uid == mine)).ConversationId,
            (await ctx.Games.SingleAsync(g => g.Uid == onMine)).ConversationId);
        Assert.False(await ctx.Games.AnyAsync(g => g.Uid == missing));
    }

    public static TheoryData<string> GameSai =>
        ["gameMode lạ", "difficultyQuizzes lạ", "totalPoints âm", "points âm", "questionText rỗng", "uid quiz không phải GUID", "position âm", "createdAt tương lai"];

    [Theory]
    [MemberData(nameof(GameSai))]
    public async Task Game_Sai_Rejected_Validation(string kind)
    {
        var (u, _) = await Kit.CreateUserAsync();
        var b = Bundle.Make(1, 1);
        switch (kind)
        {
            case "gameMode lạ": b.Data["gameMode"] = "QUIZ"; break;
            case "difficultyQuizzes lạ": b.Quizzes[0]["difficultyQuizzes"] = "VERY_HARD"; break;
            case "totalPoints âm": b.Quizzes[0]["totalPoints"] = -1m; break;
            case "points âm": b.Questions[0][0]["points"] = -1m; break;
            case "questionText rỗng": b.Questions[0][0]["questionText"] = ""; break;
            case "uid quiz không phải GUID": b.Quizzes[0]["uid"] = "abc"; break;
            case "position âm": b.Questions[0][0]["position"] = -1; break;
            default: b.Data["createdAt"] = Now(10); break;
        }

        var r = await PushOneAsync(u, Game(Guid.NewGuid(), b));

        Assert.True(r.Status == C.PushStatus.Rejected, kind);
        AssertResult(r, C.PushStatus.Rejected, C.ErrorCodes.Validation);
    }

    [Fact]
    public async Task Game_Xoa_XoaMemAttemptCuaQuiz()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (gameUid, b) = await SeedGameAsync(u);
        var attemptUid = Guid.NewGuid();
        AssertResult(await PushOneAsync(u, Attempt(attemptUid, b.QuizUid(0), [Answer(b.QuestionUid(0, 0))])), C.PushStatus.Applied);
        var seqBefore = (await AttemptAsync(attemptUid))!.SyncSeq;

        AssertResult(await PushOneAsync(u, SyncTestKit.Delete(G, gameUid, 2)), C.PushStatus.Applied);
        AssertResult(await PushOneAsync(u, SyncTestKit.Delete(G, gameUid, 3)), C.PushStatus.Ignored);

        await using var ctx = Kit.NewContext();
        var game = await ctx.Games.SingleAsync(g => g.Uid == gameUid);
        Assert.True(game.IsDeleted && game.DeletedAt != null);
        var attempt = (await AttemptAsync(attemptUid))!;
        Assert.True(attempt.IsDeleted && attempt.DeletedAt != null);
        Assert.True(attempt.SyncSeq > seqBefore);
    }

    // ── Attempt ──

    [Fact]
    public async Task Attempt_Moi_Applied_LuuAnswers()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (_, b) = await SeedGameAsync(u);
        var uid = Guid.NewGuid();

        AssertResult(await PushOneAsync(u, Attempt(uid, b.QuizUid(0),
            [Answer(b.QuestionUid(0, 0)), Answer(b.QuestionUid(0, 1), 0m, isCorrect: false, needRemember: true)], score: 5m)), C.PushStatus.Applied);

        var row = (await AttemptAsync(uid))!;
        Assert.Equal((u, C.AttemptStatus.Done, 5m, true, uid), (row.UserId, row.Status, row.Score, row.IsXpRewarded, row.RequestId));
        var answers = await AnswersAsync(row.AttemptId);
        Assert.Equal(2, answers.Count);
        Assert.Single(answers, a => a.NeedRemember && !a.IsCorrect && a.PointsEarned == 0m);
    }

    [Fact]
    public async Task Attempt_Quiz_ChuaCo_Retry_NguoiKhac_Forbidden_GameDaXoa_Ignored()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (other, _) = await Kit.CreateUserAsync();
        var (_, foreign) = await SeedGameAsync(other);
        var (deletedGame, onDeleted) = await SeedGameAsync(u);
        await PushOneAsync(u, SyncTestKit.Delete(G, deletedGame, 2));

        var a1 = Guid.NewGuid();
        var a2 = Guid.NewGuid();
        var a3 = Guid.NewGuid();
        AssertResult(await PushOneAsync(u, Attempt(a1, Guid.NewGuid(), [])), C.PushStatus.Retry, C.ErrorCodes.ParentMissing);
        AssertResult(await PushOneAsync(u, Attempt(a2, foreign.QuizUid(0), [Answer(foreign.QuestionUid(0, 0))])), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);
        AssertResult(await PushOneAsync(u, Attempt(a3, onDeleted.QuizUid(0), [Answer(onDeleted.QuestionUid(0, 0))])), C.PushStatus.Ignored);

        foreach (var a in new[] { a1, a2, a3 }) Assert.Null(await AttemptAsync(a));
    }

    public static TheoryData<string> AttemptSai =>
        ["status IN_PROGRESS", "score > totalPoints", "score âm", "câu không thuộc quiz", "pointsEarned > points", "pointsEarned âm", "requestId không phải GUID", "câu trùng"];

    [Theory]
    [MemberData(nameof(AttemptSai))]
    public async Task Attempt_Sai_Rejected_Validation(string kind)
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (_, b) = await SeedGameAsync(u);
        var (_, other) = await SeedGameAsync(u);
        var uid = Guid.NewGuid();
        var q0 = b.QuestionUid(0, 0);
        var quiz = b.QuizUid(0);
        var change = kind switch
        {
            "status IN_PROGRESS" => Attempt(uid, quiz, [Answer(q0)], status: C.AttemptStatus.InProgress),
            "score > totalPoints" => Attempt(uid, quiz, [Answer(q0)], score: 10.5m), // quiz 2 câu × 5 = 10
            "score âm" => Attempt(uid, quiz, [Answer(q0)], score: -1m),
            "câu không thuộc quiz" => Attempt(uid, quiz, [Answer(other.QuestionUid(0, 0))]),
            "pointsEarned > points" => Attempt(uid, quiz, [Answer(q0, 5.5m)]),
            "pointsEarned âm" => Attempt(uid, quiz, [Answer(q0, -1m)]),
            "requestId không phải GUID" => Attempt(uid, quiz, [Answer(q0)], requestId: "abc"),
            _ => Attempt(uid, quiz, [Answer(q0), Answer(q0)]),
        };

        var r = await PushOneAsync(u, change);

        Assert.True(r.Status == C.PushStatus.Rejected, kind);
        AssertResult(r, C.PushStatus.Rejected, C.ErrorCodes.Validation);
        Assert.Null(await AttemptAsync(uid));
    }

    [Fact]
    public async Task Attempt_VersionLonHon_ThayToanBoAnswers()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (_, b) = await SeedGameAsync(u);
        var uid = Guid.NewGuid();
        await PushOneAsync(u, Attempt(uid, b.QuizUid(0), [Answer(b.QuestionUid(0, 0)), Answer(b.QuestionUid(0, 1))]));

        // D4: sửa "cần nhớ" ⇒ tăng version lượt làm ⇒ gửi lại toàn bộ
        AssertResult(await PushOneAsync(u, Attempt(uid, b.QuizUid(0), [Answer(b.QuestionUid(0, 1), needRemember: true)], rv: 2, score: 5m)),
            C.PushStatus.Applied);

        var row = (await AttemptAsync(uid))!;
        Assert.Equal((2L, 5m), (row.RowVersion, row.Score));
        var answer = Assert.Single(await AnswersAsync(row.AttemptId));
        Assert.True(answer.NeedRemember);
    }

    [Fact]
    public async Task Attempt_VersionKhongLonHon_Ignored_VaCham()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (_, b) = await SeedGameAsync(u);
        var uid = Guid.NewGuid();
        await PushOneAsync(u, Attempt(uid, b.QuizUid(0), [Answer(b.QuestionUid(0, 0))], rv: 2));
        var before = (await AttemptAsync(uid))!;

        AssertResult(await PushOneAsync(u, Attempt(uid, b.QuizUid(0), [], rv: 2, score: 0m)), C.PushStatus.Ignored);

        var after = (await AttemptAsync(uid))!;
        Assert.Equal(10m, after.Score);
        Assert.Single(await AnswersAsync(after.AttemptId));
        Assert.True(after.SyncSeq > before.SyncSeq);
    }

    [Fact]
    public async Task Attempt_RequestIdTrung_Rejected()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (_, b) = await SeedGameAsync(u);
        var requestId = Guid.NewGuid().ToString();
        await PushOneAsync(u, Attempt(Guid.NewGuid(), b.QuizUid(0), [Answer(b.QuestionUid(0, 0))], requestId: requestId));
        var dup = Guid.NewGuid();

        AssertResult(await PushOneAsync(u, Attempt(dup, b.QuizUid(0), [Answer(b.QuestionUid(0, 0))], requestId: requestId)),
            C.PushStatus.Rejected, C.ErrorCodes.Validation);
        Assert.Null(await AttemptAsync(dup));
    }

    [Fact]
    public async Task Attempt_UidNguoiKhac_Forbidden_Xoa_Applied()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (other, _) = await Kit.CreateUserAsync();
        var (_, b) = await SeedGameAsync(u);
        var uid = Guid.NewGuid();
        await PushOneAsync(u, Attempt(uid, b.QuizUid(0), [Answer(b.QuestionUid(0, 0))]));

        AssertResult(await PushOneAsync(other, SyncTestKit.Delete(A, uid, 5)), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);
        AssertResult(await PushOneAsync(u, SyncTestKit.Delete(A, uid, 2)), C.PushStatus.Applied);

        Assert.True((await AttemptAsync(uid))!.IsDeleted);
    }
}
