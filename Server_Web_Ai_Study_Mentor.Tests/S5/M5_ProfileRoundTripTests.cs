using System.Text.Json;
using System.Text.Json.Nodes;
using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Repositories;
using Server_Web_Ai_Study_Mentor.Services;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;
using E = Server_Web_Ai_Study_Mentor.Helpers.AppConstants.SyncEntity;

namespace Server_Web_Ai_Study_Mentor.Tests.S5;

/// <summary>
/// S5-M5 — pull <c>profile</c> + <b>round-trip</b> (push như app ⇒ pull ⇒ cùng DTO) + <c>latestSeq</c> khớp con trỏ (P1, 11 Mục 3.10).
/// </summary>
[Trait("Module", "S5-M5")]
[Trait("Task", "S5-M5-T1")]
public class M5_ProfileRoundTripTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private SyncTestKit Kit => new(fx.Db);

    /// <summary>Làm tròn tới giây: PostgreSQL lưu micro giây ⇒ "O" của .NET (7 số lẻ) không khớp khi so chuỗi.</summary>
    private static readonly DateTime T0 = TruncateToSecond(DateTime.UtcNow.AddMinutes(-30));

    private static DateTime TruncateToSecond(DateTime t) => new(t.Ticks - t.Ticks % TimeSpan.TicksPerSecond, DateTimeKind.Utc);
    private static string At(int minutes) => T0.AddMinutes(minutes).ToString("O");

    private static SyncChangeDto Profile(Guid authUid) => SyncTestKit.Change(E.Profile, authUid, 2, new
    {
        updatedAt = At(0), displayName = "Bình", educationLevel = C.EducationLevel.DaiHoc, explanationStyle = "detailed",
        subjects = new[] { "math", "chemistry" }, urlAvt = "avatar_owl", level = 4, currentStreak = 2, longestStreak = 7,
    });

    [Fact]
    public async Task Profile_Pull_UidLaAuthUid_KemEmailTotalXp()
    {
        var (u, authUid) = await Kit.CreateUserAsync();
        await Kit.PushAsync(u, Profile(authUid),
            SyncTestKit.Change(E.Xp, Guid.NewGuid(), 1, new { sourceType = C.XpSourceType.Chat, sourceRefUid = Guid.NewGuid().ToString(), xpAmount = 5, createdAt = At(1) }));

        var page = await Kit.PullAsync(u, E.Profile);

        var item = Assert.Single(page.Items);
        Assert.Equal((authUid.ToString(), 2L, false), (item.Uid, item.RowVersion, item.Deleted));
        var p = SyncTestKit.Data<ProfileDto>(item);
        Assert.Equal(("Bình", 4, (long?)5), (p.DisplayName, p.Level, p.TotalXp)); // J3: server trả thêm totalXp, email
        Assert.Equal($"{authUid}@test.vn", p.Email);
        Assert.Equal(["math", "chemistry"], p.Subjects);
        Assert.Equal((item.Seq, false), (page.NextAfter, page.HasMore));
        Assert.Empty((await Kit.PullAsync(u, E.Profile, page.NextAfter)).Items); // chưa đổi ⇒ không trả lại
    }

    /// <summary>1 bộ dữ liệu đủ 9 loại app tạo (thông báo do Admin tạo — test riêng ở M2), cha trước con.</summary>
    private static List<SyncChangeDto> AppData(Guid authUid)
    {
        var conv = Guid.NewGuid();
        var quiz = Guid.NewGuid();
        var question = Guid.NewGuid();
        return
        [
            Profile(authUid),
            SyncTestKit.Change(E.Conversation, conv, 3, new { createdAt = At(0), updatedAt = At(2), title = "Hóa", subject = "chemistry", isFavorite = true, summary = "Cân bằng phương trình" }),
            SyncTestKit.Change(E.Message, Guid.NewGuid(), 2, new { conversationUid = conv.ToString(), sender = "user", content = "Fe + O2 = ?", createdAt = At(1), imageUrl = $"{authUid}/a.jpg", bookmark = true, requestId = Guid.NewGuid().ToString() }),
            SyncTestKit.Change(E.Game, Guid.NewGuid(), 1, new
            {
                gameMode = C.GameMode.Practice, createdAt = At(3), conversationUid = conv.ToString(), topic = "Phản ứng oxi hóa",
                quizzes = new[]
                {
                    new
                    {
                        uid = quiz.ToString(), totalPoints = 20.00m, difficultyQuizzes = C.Difficulty.Easy, xpReward = 0, createdAt = At(3),
                        title = (string?)null, timeLimitMinutes = (int?)null,
                        questions = new[]
                        {
                            new
                            {
                                uid = question.ToString(), questionText = "Sắt cháy tạo ra ____", questionType = C.QuestionType.FillBlank,
                                correctAnswer = "Fe3O4", difficultyQuestions = C.Difficulty.Easy, points = 20.00m, position = 0,
                                optionA = (string?)null, optionB = (string?)null, optionC = (string?)null, optionD = (string?)null,
                                acceptedAnswers = new[] { "Fe3O4", "sắt từ oxit" }, explanation = "Sắt cháy trong oxi",
                            },
                        },
                    },
                },
            }),
            SyncTestKit.Change(E.Attempt, Guid.NewGuid(), 2, new
            {
                quizUid = quiz.ToString(), status = C.AttemptStatus.Done, requestId = Guid.NewGuid().ToString(), startedAt = At(4), completedAt = At(5),
                score = 20.00m, isXpRewarded = true,
                answers = new[] { new { questionUid = question.ToString(), isCorrect = true, pointsEarned = 20.00m, selectedAnswer = "Fe3O4", needRemember = true } },
            }),
            SyncTestKit.Change(E.Xp, Guid.NewGuid(), 1, new { sourceType = C.XpSourceType.Practice, sourceRefUid = Guid.NewGuid().ToString(), xpAmount = 5, createdAt = At(5) }),
            SyncTestKit.Change(E.AiUsage, Guid.NewGuid(), 1, new { feature = C.AiFeature.Practice, provider = "vilao", model = "vgpt/gpt-6.1-sol", status = "error", createdAt = At(3), inputTokens = 120, outputTokens = 0, errorMessage = "timeout 30s" }),
            SyncTestKit.Change(E.UserReward, Guid.NewGuid(), 1, new { rewardId = 3L, status = C.RewardStatus.Unclaimed, unlockedAt = At(6), claimedAt = (string?)null }),
            SyncTestKit.Change(E.Feedback, Guid.NewGuid(), 1, new { category = C.FeedbackCategory.AiAnswer, content = "AI trả lời sai đơn vị", createdAt = At(7) }),
        ];
    }

    private static readonly Dictionary<string, Type> DtoOf = new()
    {
        [E.Profile] = typeof(ProfileDto), [E.Conversation] = typeof(ConversationDto), [E.Message] = typeof(MessageDto),
        [E.Game] = typeof(GameBundleDto), [E.Attempt] = typeof(AttemptDto), [E.Xp] = typeof(XpEntryDto),
        [E.AiUsage] = typeof(AiUsageLogDto), [E.UserReward] = typeof(UserRewardDto), [E.Feedback] = typeof(FeedbackDto),
    };

    /// <summary>JSON chuẩn hóa của 1 DTO: đọc như app rồi ghi lại (đủ field, kể cả mặc định / null).</summary>
    private static JsonNode Normalize(object data, Type dto) =>
        JsonSerializer.SerializeToNode(JsonSerializer.SerializeToElement(data, TestJson.Options).Deserialize(dto, TestJson.Options), dto, TestJson.Options)!;

    [Fact]
    public async Task RoundTrip_9Loai_PullRaDungDuLieuDaPush()
    {
        var (u, authUid) = await Kit.CreateUserAsync();
        var changes = AppData(authUid);
        var pushed = await Kit.PushAsync(u, [.. changes]);
        Assert.All(pushed.Results, r => Assert.True(r.Status == C.PushStatus.Applied, $"{r.Entity}: {r.Status} {r.ErrorCode}"));

        foreach (var change in changes)
        {
            var item = Assert.Single((await Kit.PullAsync(u, change.Entity)).Items);
            var sent = Normalize(change.Data, DtoOf[change.Entity]);
            var got = Normalize(item.Data, DtoOf[change.Entity]);
            if (change.Entity == E.Profile) { got["email"] = null; got["totalXp"] = null; } // field server sở hữu (J3)

            Assert.True(JsonNode.DeepEquals(sent, got), $"{change.Entity}:\n gửi: {sent.ToJsonString()}\n nhận: {got.ToJsonString()}");
            Assert.Equal((change.Uid, change.RowVersion, false), (item.Uid, item.RowVersion, item.Deleted));
        }
    }

    [Fact]
    public async Task LatestSeq_KhopConTroSauKhiPullHet()
    {
        var (u, authUid) = await Kit.CreateUserAsync();
        await Kit.PushAsync(u, [.. AppData(authUid)]);
        await using (var c = await fx.Db.OpenConnectionAsync())
        {
            // Dòng bị lọc khi pull nhưng vẫn nằm trong latestSeq: ai_usage cũ + thông báo chưa gửi (P1)
            await ExecAsync(c, $"UPDATE ai_usage_logs SET created_at = now() - interval '5 days' WHERE user_id = {u}");
            var id = await NotificationAsync(c, u);
            await ExecAsync(c, $"UPDATE notifications SET status = 'scheduled' WHERE notification_id = {id}");
        }
        Dictionary<string, long> latest;
        await using (var ctx = Kit.NewContext())
            latest = (await new SettingService(new SettingRepository(ctx), new SyncStatsRepository(ctx)).GetConfigAsync(u, null)).LatestSeq;

        foreach (var entity in E.Order)
        {
            var (_, cursor, _) = await Kit.PullAllAsync(u, entity);
            // con trỏ ≥ latestSeq ⇒ lượt sau app bỏ qua loại này (1 request /config là đủ — 11 Mục 3.10)
            Assert.True(cursor >= latest[entity], $"{entity}: con trỏ {cursor} < latestSeq {latest[entity]}");
        }
    }

    [Fact]
    public async Task TaiKhoanKhac_KhongThayGi_Ca10Loai()
    {
        var (a, authA) = await Kit.CreateUserAsync();
        var (b, _) = await Kit.CreateUserAsync();
        await Kit.PushAsync(a, [.. AppData(authA)]);

        foreach (var entity in E.Order.Where(e => e != E.Profile))
            Assert.Empty((await Kit.PullAsync(b, entity)).Items);
        var own = Assert.Single((await Kit.PullAsync(b, E.Profile)).Items); // profile = chính mình
        Assert.NotEqual(authA.ToString(), own.Uid);
    }
}
