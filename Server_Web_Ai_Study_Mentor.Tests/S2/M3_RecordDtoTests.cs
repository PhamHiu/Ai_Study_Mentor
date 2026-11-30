using System.Text.Json.Nodes;
using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

namespace Server_Web_Ai_Study_Mentor.Tests.S2;

/// <summary>
/// S2-M3 — DTO bản ghi (<c>data</c> của từng loại, 05 Mục 5.3). Mỗi DTO 2 test:
/// đọc JSON TỐI THIỂU như app gửi (app bỏ field mặc định / null — J1, J2) ⇒ default đúng;
/// ghi JSON ⇒ đúng tập tên camelCase như app.
/// </summary>
public class M3_RecordDtoTests
{
    private const string T = "2026-11-21T01:02:03.0000000Z";

    private static void AssertKeys(JsonNode node, params string[] expected) =>
        Assert.Equal(expected.Order(), node.AsObject().Select(p => p.Key).Order());

    // ── T1 · 6 DTO app đã có ──

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T1")]
    public void Conversation_DocToiThieu()
    {
        var d = TestJson.Deserialize<ConversationDto>($$"""{"createdAt":"{{T}}","updatedAt":"{{T}}"}""");

        Assert.Equal(new ConversationDto(T, T, Title: null, Subject: null, IsFavorite: false, Summary: null), d);
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T1")]
    public void Conversation_GhiJson() =>
        AssertKeys(TestJson.SerializeToNode(new ConversationDto(T, T, "Tiêu đề", "MATH", true, "Tóm tắt")),
            "title", "subject", "isFavorite", "summary", "createdAt", "updatedAt");

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T1")]
    public void Message_DocToiThieu()
    {
        var d = TestJson.Deserialize<MessageDto>($$"""{"conversationUid":"c1","sender":"user","content":"Hỏi","createdAt":"{{T}}"}""");

        Assert.Equal(new MessageDto("c1", "user", "Hỏi", T, ImageUrl: null, Bookmark: false, RequestId: null), d);
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T1")]
    public void Message_GhiJson() =>
        AssertKeys(TestJson.SerializeToNode(new MessageDto("c1", "ai", "Đáp", T, "https://x/a.png", true, "r1")),
            "conversationUid", "sender", "content", "imageUrl", "bookmark", "requestId", "createdAt");

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T1")]
    public void XpEntry_DocToiThieu()
    {
        var d = TestJson.Deserialize<XpEntryDto>($$"""{"sourceType":"chat","sourceRefUid":"m1","xpAmount":5,"createdAt":"{{T}}"}""");

        Assert.Equal(new XpEntryDto("chat", "m1", 5, T), d);
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T1")]
    public void XpEntry_GhiJson() =>
        AssertKeys(TestJson.SerializeToNode(new XpEntryDto("quiz", "a1", 20, T)),
            "sourceType", "sourceRefUid", "xpAmount", "createdAt");

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T1")]
    public void AiUsageLog_DocToiThieu()
    {
        var d = TestJson.Deserialize<AiUsageLogDto>(
            $$"""{"feature":"chat","provider":"deepseek","model":"deepseek-v4.1-flash","status":"error","createdAt":"{{T}}"}""");

        Assert.Equal(new AiUsageLogDto("chat", "deepseek", "deepseek-v4.1-flash", "error", T,
            InputTokens: 0, OutputTokens: 0, ErrorMessage: null), d);
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T1")]
    public void AiUsageLog_GhiJson() =>
        AssertKeys(TestJson.SerializeToNode(new AiUsageLogDto("chat", "vilao", "m", "success", T, 10, 20, null)),
            "feature", "provider", "model", "inputTokens", "outputTokens", "status", "errorMessage", "createdAt",
            "keyRef", "quotaGroup");

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T1")]
    public void UserReward_DocToiThieu()
    {
        var d = TestJson.Deserialize<UserRewardDto>($$"""{"rewardId":3,"status":"unclaimed","unlockedAt":"{{T}}"}""");

        Assert.Equal(new UserRewardDto(3, "unclaimed", T, ClaimedAt: null), d);
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T1")]
    public void UserReward_GhiJson() =>
        AssertKeys(TestJson.SerializeToNode(new UserRewardDto(3, "claimed", T, T)),
            "rewardId", "status", "unlockedAt", "claimedAt");

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T1")]
    public void Feedback_DocToiThieu()
    {
        var d = TestJson.Deserialize<FeedbackDto>($$"""{"category":"bug","content":"Lỗi","createdAt":"{{T}}"}""");

        Assert.Equal(new FeedbackDto("bug", "Lỗi", T, Status: "new", AdminNote: null), d);
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T1")]
    public void Feedback_GhiJson() =>
        AssertKeys(TestJson.SerializeToNode(new FeedbackDto("bug", "Lỗi", T, "done", "Đã sửa")),
            "category", "content", "status", "adminNote", "createdAt");

    // ── T2 · 4 DTO mới (S0.2) ──

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T2")]
    public void Profile_DocToiThieu()
    {
        // App push: không có email, totalXp (server sở hữu); bỏ subjects=[], level=1, streak=0
        var d = TestJson.Deserialize<ProfileDto>($$"""{"updatedAt":"{{T}}"}""");

        Assert.Equal(T, d.UpdatedAt);
        Assert.Null(d.DisplayName);
        Assert.Null(d.EducationLevel);
        Assert.Null(d.ExplanationStyle);
        Assert.Null(d.UrlAvt);
        Assert.Empty(d.Subjects);
        Assert.Equal(1, d.Level);
        Assert.Equal(0, d.CurrentStreak);
        Assert.Equal(0, d.LongestStreak);
        Assert.Null(d.Email);
        Assert.Null(d.TotalXp);
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T2")]
    public void Profile_GhiJson()
    {
        var node = TestJson.SerializeToNode(new ProfileDto(T, "An", "THPT", "concise", ["MATH"], "owl", 3, 2, 5, "a@x.vn", 300));

        AssertKeys(node, "displayName", "educationLevel", "explanationStyle", "subjects", "urlAvt",
            "level", "currentStreak", "longestStreak", "updatedAt", "email", "totalXp");
        Assert.Equal("MATH", (string?)node["subjects"]![0]);
        Assert.Equal(300L, (long?)node["totalXp"]);
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T2")]
    public void Profile_SubjectsNull_LaRong()
    {
        // coerce: server không bao giờ để Subjects null (J4 phía server khi ghi lại)
        Assert.Empty(new ProfileDto(T).Subjects);
        Assert.Empty(TestJson.Deserialize<ProfileDto>($$"""{"updatedAt":"{{T}}","subjects":null}""").Subjects);
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T2")]
    public void GameBundle_DocGoi1Quiz2Cau()
    {
        const string json = $$"""
            {"gameMode":"STANDARD","createdAt":"{{T}}","quizzes":[
              {"uid":"q1","totalPoints":10.5,"difficultyQuizzes":"EASY","xpReward":20,"createdAt":"{{T}}","questions":[
                {"uid":"k1","questionText":"1+1?","questionType":"MULTIPLE_CHOICE","optionA":"1","optionB":"2",
                 "correctAnswer":"B","difficultyQuestions":"EASY","points":5.25,"position":0},
                {"uid":"k2","questionText":"Thủ đô?","questionType":"FILL_BLANK","correctAnswer":"Hà Nội",
                 "acceptedAnswers":["Ha Noi"],"explanation":"…","difficultyQuestions":"EASY","points":5.25,"position":1}]}]}
            """;

        var g = TestJson.Deserialize<GameBundleDto>(json);

        Assert.Equal("STANDARD", g.GameMode);
        Assert.Null(g.ConversationUid);
        Assert.Null(g.Topic);
        var quiz = Assert.Single(g.Quizzes);
        Assert.Equal(10.5m, quiz.TotalPoints);
        Assert.Null(quiz.Title);
        Assert.Null(quiz.TimeLimitMinutes);
        Assert.Equal(20, quiz.XpReward);
        Assert.Equal(2, quiz.Questions.Count);
        var k1 = quiz.Questions[0];
        Assert.Equal(5.25m, k1.Points);
        Assert.Equal("2", k1.OptionB);
        Assert.Null(k1.OptionC);
        Assert.Empty(k1.AcceptedAnswers); // app bỏ acceptedAnswers=[]
        Assert.Null(k1.Explanation);
        Assert.Equal(["Ha Noi"], quiz.Questions[1].AcceptedAnswers);
        Assert.Equal(1, quiz.Questions[1].Position);
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T2")]
    public void GameBundle_GhiJson()
    {
        var question = new GameBundleDto.QuestionDto("k1", "1+1?", "MULTIPLE_CHOICE", "B", "EASY", 5m, 0,
            "1", "2", "3", "4", ["b"], "Vì…");
        var quiz = new GameBundleDto.QuizDto("q1", 5m, "EASY", 20, T, [question], "Màn 1", 3);
        var node = TestJson.SerializeToNode(new GameBundleDto("PRACTICE", T, [quiz], "c1", "Phân số"));

        AssertKeys(node, "conversationUid", "gameMode", "topic", "createdAt", "quizzes");
        var q = node["quizzes"]![0]!;
        AssertKeys(q, "uid", "title", "totalPoints", "timeLimitMinutes", "difficultyQuizzes", "xpReward", "createdAt", "questions");
        AssertKeys(q["questions"]![0]!, "uid", "questionText", "questionType", "optionA", "optionB", "optionC", "optionD",
            "correctAnswer", "acceptedAnswers", "explanation", "difficultyQuestions", "points", "position");
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T2")]
    public void Attempt_DocToiThieu()
    {
        const string json = $$"""
            {"quizUid":"q1","status":"DONE","requestId":"a1","startedAt":"{{T}}",
             "answers":[{"questionUid":"k1","isCorrect":true,"pointsEarned":5.25}]}
            """;

        var a = TestJson.Deserialize<AttemptDto>(json);

        Assert.Equal("DONE", a.Status);
        Assert.Null(a.Score);
        Assert.False(a.IsXpRewarded);
        Assert.Null(a.CompletedAt);
        var ans = Assert.Single(a.Answers);
        Assert.Equal(new AttemptDto.AnswerDto("k1", true, 5.25m, SelectedAnswer: null, NeedRemember: false), ans);
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T2")]
    public void Attempt_GhiJson()
    {
        var node = TestJson.SerializeToNode(new AttemptDto("q1", "DONE", "a1", T,
            [new AttemptDto.AnswerDto("k1", false, 0m, "A", true)], 7.5m, true, T));

        AssertKeys(node, "quizUid", "status", "score", "isXpRewarded", "requestId", "startedAt", "completedAt", "answers");
        AssertKeys(node["answers"]![0]!, "questionUid", "selectedAnswer", "isCorrect", "pointsEarned", "needRemember");
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T2")]
    public void Notification_DocToiThieu()
    {
        var d = TestJson.Deserialize<NotificationDto>($$"""{"type":"reminder","title":"Ôn bài","body":"…","createdAt":"{{T}}"}""");

        Assert.Equal(new NotificationDto("reminder", "Ôn bài", "…", T, IsRead: false, SentAt: null), d);
    }

    [Fact, Trait("Module", "S2-M3"), Trait("Task", "S2-M3-T2")]
    public void Notification_GhiJson() =>
        AssertKeys(TestJson.SerializeToNode(new NotificationDto("system", "Tiêu đề", "Nội dung", T, true, T)),
            "type", "title", "body", "isRead", "sentAt", "createdAt");
}
