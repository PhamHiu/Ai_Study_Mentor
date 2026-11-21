using System.Text.Json;
using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S5;

/// <summary>S5-M4 — pull <c>game</c> (+ quizzes + questions) + <c>attempt</c> (+ answers) (11 Mục 2.6; 05 Mục 5.3).</summary>
[Trait("Module", "S5-M4")]
[Trait("Task", "S5-M4-T1")]
public class M4_GameAttemptPullTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private SyncTestKit Kit => new(fx.Db);

    private static string Now(int addMinutes = 0) => DateTime.UtcNow.AddMinutes(addMinutes).ToString("O");

    private sealed record Bundle(Guid GameUid, List<Guid> QuizUids, List<List<Guid>> QuestionUids, object Data);

    /// <summary>Gói game như app gửi; câu hỏi gửi theo position NGƯỢC để kiểm server trả theo position.</summary>
    private static Bundle MakeBundle(int quizzes, int questions, Guid? conversationUid = null)
    {
        var quizUids = Enumerable.Range(0, quizzes).Select(_ => Guid.NewGuid()).ToList();
        var questionUids = quizUids.Select(_ => Enumerable.Range(0, questions).Select(_ => Guid.NewGuid()).ToList()).ToList();
        var data = new
        {
            gameMode = C.GameMode.Standard, createdAt = Now(), topic = "Hình học",
            conversationUid = conversationUid?.ToString(),
            quizzes = quizUids.Select((q, qi) => new
            {
                uid = q.ToString(), title = $"Màn {qi + 1}", totalPoints = 10m * questions, difficultyQuizzes = C.Difficulty.Medium,
                xpReward = 40, createdAt = Now(), timeLimitMinutes = (int?)null,
                questions = questionUids[qi].Select((u, i) => new
                {
                    uid = u.ToString(), questionText = $"Câu {i}", questionType = C.QuestionType.FillBlank, correctAnswer = "5",
                    difficultyQuestions = C.Difficulty.Medium, points = 10m, position = i,
                    acceptedAnswers = new[] { "5", "năm" }, explanation = (string?)null,
                }).Reverse(),
            }),
        };
        return new Bundle(Guid.NewGuid(), quizUids, questionUids, data);
    }

    private static SyncChangeDto Game(Bundle b) => SyncTestKit.Change(C.SyncEntity.Game, b.GameUid, 1, b.Data);

    private static SyncChangeDto Attempt(Guid uid, Bundle b, long rv = 1, params (Guid Question, decimal Points, bool NeedRemember)[] answers) =>
        SyncTestKit.Change(C.SyncEntity.Attempt, uid, rv, new
        {
            quizUid = b.QuizUids[0].ToString(), status = C.AttemptStatus.Done, requestId = uid.ToString(),
            startedAt = Now(-10), completedAt = Now(), score = answers.Sum(a => a.Points), isXpRewarded = true,
            answers = answers.Select(a => new { questionUid = a.Question.ToString(), isCorrect = a.Points > 0, pointsEarned = a.Points, selectedAnswer = "5", needRemember = a.NeedRemember }),
        });

    [Fact]
    public async Task Game_Pull_DuGoi_CauHoiTheoPosition()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var b = MakeBundle(quizzes: 2, questions: 3);
        await Kit.PushAsync(u, Game(b));

        var item = Assert.Single((await Kit.PullAsync(u, C.SyncEntity.Game)).Items);

        Assert.Equal(b.GameUid.ToString(), item.Uid);
        var g = SyncTestKit.Data<GameBundleDto>(item);
        Assert.Equal((C.GameMode.Standard, "Hình học", (string?)null), (g.GameMode, g.Topic, g.ConversationUid));
        Assert.Equal(b.QuizUids.Select(x => x.ToString()), g.Quizzes.Select(q => q.Uid));
        var quiz = g.Quizzes[0];
        Assert.Equal(("Màn 1", 30m, C.Difficulty.Medium, 40, (int?)null), (quiz.Title, quiz.TotalPoints, quiz.DifficultyQuizzes, quiz.XpReward, quiz.TimeLimitMinutes));
        Assert.Equal(b.QuestionUids[0].Select(x => x.ToString()), quiz.Questions.Select(q => q.Uid));
        Assert.Equal([0, 1, 2], quiz.Questions.Select(q => q.Position));
        var q0 = quiz.Questions[0];
        Assert.Equal(("Câu 0", C.QuestionType.FillBlank, "5", 10m), (q0.QuestionText, q0.QuestionType, q0.CorrectAnswer, q0.Points));
        Assert.Equal(["5", "năm"], q0.AcceptedAnswers);
    }

    [Fact]
    public async Task Game_ConversationUid_HoiThoaiDaXoaThiNull()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        await Kit.PushAsync(u, SyncTestKit.Change(C.SyncEntity.Conversation, conv, 1, new { createdAt = Now(), updatedAt = Now() }));
        var b = MakeBundle(1, 1, conv);
        await Kit.PushAsync(u, Game(b));

        var g = SyncTestKit.Data<GameBundleDto>(Assert.Single((await Kit.PullAsync(u, C.SyncEntity.Game)).Items));
        Assert.Equal(conv.ToString(), g.ConversationUid);

        // Xóa mềm hội thoại: games.conversation_id vẫn còn ⇒ KHÔNG được trả uid hội thoại đã xóa —
        // app thấy "chưa có cha" sẽ dừng pull cả loại game (11 Mục 3.1)
        await Kit.PushAsync(u, SyncTestKit.Delete(C.SyncEntity.Conversation, conv, 2));
        await Kit.PushAsync(u, Game(b)); // game đã có ⇒ IGNORED + chạm ⇒ seq mới
        var after = SyncTestKit.Data<GameBundleDto>(Assert.Single((await Kit.PullAsync(u, C.SyncEntity.Game)).Items));
        Assert.Null(after.ConversationUid);
    }

    [Fact]
    public async Task Attempt_Pull_KemAnswers_QuizUid_SuaThiRaBanMoi()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var b = MakeBundle(1, 2);
        var uid = Guid.NewGuid();
        await Kit.PushAsync(u, Game(b), Attempt(uid, b, 1, (b.QuestionUids[0][0], 10m, false), (b.QuestionUids[0][1], 0m, false)));

        var first = await Kit.PullAsync(u, C.SyncEntity.Attempt);
        var a = SyncTestKit.Data<AttemptDto>(Assert.Single(first.Items));
        Assert.Equal((b.QuizUids[0].ToString(), C.AttemptStatus.Done, uid.ToString(), (decimal?)10m, true),
            (a.QuizUid, a.Status, a.RequestId, a.Score, a.IsXpRewarded));
        Assert.Equal(2, a.Answers.Count);
        Assert.Contains(a.Answers, x => x.QuestionUid == b.QuestionUids[0][0].ToString() && x.IsCorrect && x.PointsEarned == 10m);

        // D4: đổi "cần nhớ" ⇒ version mới ⇒ pull từ con trỏ cũ thấy bản mới
        await Kit.PushAsync(u, Attempt(uid, b, 2, (b.QuestionUids[0][1], 0m, true)));
        var next = Assert.Single((await Kit.PullAsync(u, C.SyncEntity.Attempt, first.NextAfter)).Items);
        var a2 = SyncTestKit.Data<AttemptDto>(next);
        Assert.Equal(2, next.RowVersion);
        var answer = Assert.Single(a2.Answers);
        Assert.True(answer.NeedRemember);
    }

    [Fact]
    public async Task GameDaXoa_GameVaAttemptLaTombstone()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var b = MakeBundle(1, 1);
        var attempt = Guid.NewGuid();
        await Kit.PushAsync(u, Game(b), Attempt(attempt, b, 1, (b.QuestionUids[0][0], 10m, false)));
        await Kit.PushAsync(u, SyncTestKit.Delete(C.SyncEntity.Game, b.GameUid, 2));

        var g = Assert.Single((await Kit.PullAsync(u, C.SyncEntity.Game)).Items);
        var a = Assert.Single((await Kit.PullAsync(u, C.SyncEntity.Attempt)).Items);

        Assert.True(g.Deleted && a.Deleted);
        Assert.Equal("{}", JsonSerializer.Serialize(g.Data));
        Assert.Equal("{}", JsonSerializer.Serialize(a.Data));
    }

    [Fact]
    public async Task KhongThayGameAttemptUserKhac()
    {
        var (a, _) = await Kit.CreateUserAsync();
        var (other, _) = await Kit.CreateUserAsync();
        var b = MakeBundle(1, 1);
        await Kit.PushAsync(a, Game(b), Attempt(Guid.NewGuid(), b, 1, (b.QuestionUids[0][0], 10m, false)));

        Assert.Empty((await Kit.PullAsync(other, C.SyncEntity.Game)).Items);
        Assert.Empty((await Kit.PullAsync(other, C.SyncEntity.Attempt)).Items);
    }
}
