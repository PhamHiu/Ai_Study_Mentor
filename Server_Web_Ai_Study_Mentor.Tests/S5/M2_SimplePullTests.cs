using System.Text.Json;
using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S5;

/// <summary>
/// S5-M2 — pull <c>feedback</c>, <c>xp</c>, <c>user_reward</c>, <c>ai_usage</c> (2 ngày), <c>notification</c> (đã gửi)
/// (kế hoạch S5; 11 Mục 2.6, 3.1 D1, 3.7, 3.10). Dữ liệu tạo bằng push thật.
/// </summary>
[Trait("Module", "S5-M2")]
[Trait("Task", "S5-M2-T1")]
public class M2_SimplePullTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private SyncTestKit Kit => new(fx.Db);

    private static string Now(int addMinutes = 0) => DateTime.UtcNow.AddMinutes(addMinutes).ToString("O");

    private static SyncChangeDto Feedback(Guid uid) =>
        SyncTestKit.Change(C.SyncEntity.Feedback, uid, 1, new { category = C.FeedbackCategory.Bug, content = "Lỗi", createdAt = Now() });

    private static SyncChangeDto Xp(Guid uid, int amount = 20) =>
        SyncTestKit.Change(C.SyncEntity.Xp, uid, 1, new { sourceType = C.XpSourceType.Quiz, sourceRefUid = Guid.NewGuid().ToString(), xpAmount = amount, createdAt = Now() });

    private static SyncChangeDto Reward(Guid uid, long rewardId = 1) =>
        SyncTestKit.Change(C.SyncEntity.UserReward, uid, 1, new { rewardId, status = C.RewardStatus.Claimed, unlockedAt = Now(-5), claimedAt = Now() });

    private static SyncChangeDto Usage(Guid uid) =>
        SyncTestKit.Change(C.SyncEntity.AiUsage, uid, 1, new { feature = C.AiFeature.Chat, provider = "deepseek", model = "deepseek-v4.1-flash", status = "success", createdAt = Now(), inputTokens = 10 });

    private async Task ExecAsync(string sql)
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        await SqlSeed.ExecAsync(c, sql);
    }

    /// <summary>Thông báo Admin tạo (status mặc định <c>sent</c>) ⇒ uid.</summary>
    private async Task<Guid> NotificationAsync(long userId, string status = "sent")
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        var id = await SqlSeed.NotificationAsync(c, userId);
        await SqlSeed.ExecAsync(c, $"UPDATE notifications SET status = '{status}', sent_at = now() WHERE notification_id = {id}");
        return (Guid)(await ScalarAsync(c, $"SELECT uid FROM notifications WHERE notification_id = {id}"))!;
    }

    [Fact]
    public async Task Feedback_Pull_TangDanTheoSeq_CoStatusAdminNoteCuaAdmin()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var a = Guid.NewGuid();
        var b = Guid.NewGuid();
        await Kit.PushAsync(u, Feedback(a), Feedback(b));
        await ExecAsync($"UPDATE feedback SET status = 'done', admin_note = 'Đã sửa' WHERE uid = '{a}'"); // Admin trả lời ⇒ seq mới

        var page = await Kit.PullAsync(u, C.SyncEntity.Feedback);

        Assert.Equal([b.ToString(), a.ToString()], page.Items.Select(i => i.Uid)); // a sửa sau ⇒ seq lớn hơn
        Assert.True(page.Items[0].Seq < page.Items[1].Seq);
        Assert.Equal((page.Items[^1].Seq, false), (page.NextAfter, page.HasMore));
        var dto = SyncTestKit.Data<FeedbackDto>(page.Items[1]);
        Assert.Equal((C.FeedbackCategory.Bug, "Lỗi", "done", "Đã sửa"), (dto.Category, dto.Content, dto.Status, dto.AdminNote));
        Assert.EndsWith("Z", dto.CreatedAt); // J6
        Assert.Equal(1, page.Items[1].RowVersion);
    }

    [Fact]
    public async Task Xp_Reward_Pull_DungField()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var xp = Guid.NewGuid();
        var reward = Guid.NewGuid();
        await Kit.PushAsync(u, Xp(xp, 25), Reward(reward));

        var xpItem = Assert.Single((await Kit.PullAsync(u, C.SyncEntity.Xp)).Items);
        var rewardItem = Assert.Single((await Kit.PullAsync(u, C.SyncEntity.UserReward)).Items);

        var x = SyncTestKit.Data<XpEntryDto>(xpItem);
        Assert.Equal((xp.ToString(), C.XpSourceType.Quiz, 25), (xpItem.Uid, x.SourceType, x.XpAmount));
        Assert.True(Guid.TryParse(x.SourceRefUid, out _));
        var r = SyncTestKit.Data<UserRewardDto>(rewardItem);
        Assert.Equal((reward.ToString(), 1L, C.RewardStatus.Claimed), (rewardItem.Uid, r.RewardId, r.Status));
        Assert.NotNull(r.ClaimedAt);
    }

    [Fact]
    public async Task AiUsage_Chi2NgayGanNhat_NhungConTroVuotQua()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var recent = Guid.NewGuid();
        var old = Guid.NewGuid();
        await Kit.PushAsync(u, Usage(recent), Usage(old));
        await ExecAsync($"UPDATE ai_usage_logs SET created_at = now() - interval '3 days' WHERE uid = '{old}'"); // seq mới, nhưng cũ

        var page = await Kit.PullAsync(u, C.SyncEntity.AiUsage);

        var item = Assert.Single(page.Items);
        Assert.Equal(recent.ToString(), item.Uid);
        var d = SyncTestKit.Data<AiUsageLogDto>(item);
        Assert.Equal((C.AiFeature.Chat, "deepseek", 10, 0), (d.Feature, d.Provider, d.InputTokens, d.OutputTokens));
        Assert.True(page.NextAfter > item.Seq, "P1: con trỏ phải đi qua cả dòng bị lọc");
        Assert.Empty((await Kit.PullAsync(u, C.SyncEntity.AiUsage, page.NextAfter)).Items);
    }

    [Fact]
    public async Task Notification_ChiDaGui_GuiXongThiCo()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var sent = await NotificationAsync(u);
        var scheduled = await NotificationAsync(u, "scheduled");

        var first = await Kit.PullAsync(u, C.SyncEntity.Notification);

        var item = Assert.Single(first.Items);
        Assert.Equal(sent.ToString(), item.Uid);
        var n = SyncTestKit.Data<NotificationDto>(item);
        Assert.Equal(("system", "Tiêu đề", "Nội dung", false), (n.Type, n.Title, n.Body, n.IsRead));
        Assert.NotNull(n.SentAt);

        await ExecAsync($"UPDATE notifications SET status = 'sent' WHERE uid = '{scheduled}'"); // đến giờ gửi ⇒ seq mới
        var next = await Kit.PullAsync(u, C.SyncEntity.Notification, first.NextAfter);
        Assert.Equal(scheduled.ToString(), Assert.Single(next.Items).Uid);
    }

    [Fact]
    public async Task DaXoa_TraTombstone_DataRong()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await Kit.PushAsync(u, Feedback(uid));
        await Kit.PushAsync(u, SyncTestKit.Delete(C.SyncEntity.Feedback, uid, 2));

        var item = Assert.Single((await Kit.PullAsync(u, C.SyncEntity.Feedback)).Items);

        Assert.Equal((true, 2L), (item.Deleted, item.RowVersion));
        Assert.Equal("{}", JsonSerializer.Serialize(item.Data));
    }

    public static TheoryData<string> Entities =>
        [C.SyncEntity.Feedback, C.SyncEntity.Xp, C.SyncEntity.UserReward, C.SyncEntity.AiUsage, C.SyncEntity.Notification];

    [Theory]
    [MemberData(nameof(Entities))]
    public async Task KhongThayDuLieuUserKhac(string entity)
    {
        var (a, _) = await Kit.CreateUserAsync();
        var (b, _) = await Kit.CreateUserAsync();
        await Kit.PushAsync(a, Feedback(Guid.NewGuid()), Xp(Guid.NewGuid()), Reward(Guid.NewGuid()), Usage(Guid.NewGuid()));
        await NotificationAsync(a);

        Assert.Single((await Kit.PullAsync(a, entity)).Items);
        Assert.Empty((await Kit.PullAsync(b, entity)).Items); // L6
    }

    [Fact]
    public async Task Cham_D1_PullLaiTuConTroCuVanThay()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await Kit.PushAsync(u, Xp(uid));
        var cursor = (await Kit.PullAsync(u, C.SyncEntity.Xp)).NextAfter;

        await Kit.PushAsync(u, Xp(uid)); // IGNORED + chạm

        Assert.Equal(uid.ToString(), Assert.Single((await Kit.PullAsync(u, C.SyncEntity.Xp, cursor)).Items).Uid);
    }

    [Fact]
    public async Task PhanTrang_5Dong_Limit2_3Trang_PullLaiRong()
    {
        var (u, _) = await Kit.CreateUserAsync();
        await Kit.PushAsync(u, Enumerable.Range(0, 5).Select(_ => Xp(Guid.NewGuid(), 5)).ToArray());

        var first = await Kit.PullAsync(u, C.SyncEntity.Xp, limit: 2);
        var (items, cursor, pages) = await Kit.PullAllAsync(u, C.SyncEntity.Xp, limit: 2);

        Assert.Equal((2, true), (first.Items.Count, first.HasMore));
        Assert.Equal((5, 3), (items.Count, pages));
        Assert.Equal(items.Select(i => i.Seq).Order(), items.Select(i => i.Seq)); // tăng dần, không trùng
        Assert.Equal(5, items.Select(i => i.Uid).Distinct().Count());
        var again = await Kit.PullAsync(u, C.SyncEntity.Xp, cursor);
        Assert.Equal((0, cursor, false), (again.Items.Count, again.NextAfter, again.HasMore));
    }
}
