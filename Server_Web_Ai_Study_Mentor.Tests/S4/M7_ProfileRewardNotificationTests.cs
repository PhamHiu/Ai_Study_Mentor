using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S4;

/// <summary>
/// S4-M7 — <c>ProfileSyncHandler</c> + <c>UserRewardSyncHandler</c> (D3 gộp, S0.3 #9) + <c>NotificationSyncHandler</c> (D3 <c>isRead</c>)
/// (kế hoạch S4.4 #1, #8, #9; 11 Mục 3.1 D1, 3.2 D3).
/// </summary>
[Trait("Module", "S4-M7")]
[Trait("Task", "S4-M7-T1")]
public class M7_ProfileRewardNotificationTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private SyncTestKit Kit => new(fx.Db);
    private const string P = C.SyncEntity.Profile;
    private const string R = C.SyncEntity.UserReward;
    private const string N = C.SyncEntity.Notification;

    private static string Now(int addMinutes = 0) => DateTime.UtcNow.AddMinutes(addMinutes).ToString("O");

    private async Task<SyncChangeResultDto> PushOneAsync(long userId, SyncChangeDto change) =>
        Assert.Single((await Kit.PushAsync(userId, change)).Results);

    private static void AssertResult(SyncChangeResultDto r, string status, string? errorCode = null) =>
        Assert.Equal((status, errorCode), (r.Status, r.ErrorCode));

    // ── Profile ──

    private static SyncChangeDto Profile(Guid authUid, long rv = 2, string? displayName = "An", string? educationLevel = C.EducationLevel.Thpt,
        string[]? subjects = null, int level = 3) =>
        SyncTestKit.Change(P, authUid, rv, new
        {
            updatedAt = Now(), displayName, educationLevel, explanationStyle = "simple", subjects = subjects ?? ["math", "physics"],
            urlAvt = "avatar_owl", level, currentStreak = 4, longestStreak = 9,
            // field server sở hữu — app (bản cũ / bị sửa) gửi lên cũng bỏ qua
            email = "hack@x.vn", totalXp = 999999, role = "admin", status = "locked",
        });

    private async Task<User> UserAsync(long userId)
    {
        await using var ctx = Kit.NewContext();
        return await ctx.Users.AsNoTracking().SingleAsync(u => u.UserId == userId);
    }

    [Fact]
    public async Task Profile_CapNhatFieldApp_BoQuaFieldServer()
    {
        var (u, authUid) = await Kit.CreateUserAsync();
        var before = await UserAsync(u);

        AssertResult(await PushOneAsync(u, Profile(authUid)), C.PushStatus.Applied);

        var after = await UserAsync(u);
        Assert.Equal(("An", C.EducationLevel.Thpt, "simple", "avatar_owl", 3, 4, 9, 2L),
            (after.DisplayName, after.EducationLevel, after.ExplanationStyle, after.UrlAvt, after.Level, after.CurrentStreak, after.LongestStreak, after.RowVersion));
        Assert.Equal("""["math","physics"]""", after.Subjects!.Replace(" ", ""));
        Assert.Equal((before.Email, before.TotalXp, before.Role, before.Status), (after.Email, after.TotalXp, after.Role, after.Status));
    }

    [Fact]
    public async Task Profile_UidNguoiKhac_Forbidden_XoaRejected()
    {
        var (a, authA) = await Kit.CreateUserAsync();
        var (b, _) = await Kit.CreateUserAsync();

        AssertResult(await PushOneAsync(b, Profile(authA, displayName: "Chiếm")), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);
        AssertResult(await PushOneAsync(a, SyncTestKit.Delete(P, authA, 5)), C.PushStatus.Rejected, C.ErrorCodes.Validation);

        Assert.Null((await UserAsync(a)).DisplayName);
    }

    [Fact]
    public async Task Profile_VersionKhongLonHon_Ignored_VaCham()
    {
        var (u, authUid) = await Kit.CreateUserAsync();
        await PushOneAsync(u, Profile(authUid, rv: 3, displayName: "Bản server"));
        var before = await UserAsync(u);

        AssertResult(await PushOneAsync(u, Profile(authUid, rv: 3, displayName: "Bản cũ")), C.PushStatus.Ignored);

        var after = await UserAsync(u);
        Assert.Equal("Bản server", after.DisplayName);
        Assert.True(after.SyncSeq > before.SyncSeq);
    }

    [Fact]
    public async Task Profile_ChiFieldBatBuoc_DungMacDinh()
    {
        var (u, authUid) = await Kit.CreateUserAsync();

        // J1: app không gửi null / [] / level = 1 / streak = 0
        AssertResult(await PushOneAsync(u, SyncTestKit.Change(P, authUid, 2, new { updatedAt = Now() })), C.PushStatus.Applied);

        var row = await UserAsync(u);
        Assert.Equal(((string?)null, 1, 0, "[]"), (row.DisplayName, row.Level, row.CurrentStreak, row.Subjects));
    }

    public static TheoryData<string> ProfileSai => ["educationLevel lạ", "displayName > 100", "level 0", "updatedAt tương lai"];

    [Theory]
    [MemberData(nameof(ProfileSai))]
    public async Task Profile_Sai_Rejected_Validation(string kind)
    {
        var (u, authUid) = await Kit.CreateUserAsync();
        var change = kind switch
        {
            "educationLevel lạ" => Profile(authUid, educationLevel: "mau_giao"),
            "displayName > 100" => Profile(authUid, displayName: new string('a', 101)),
            "level 0" => Profile(authUid, level: 0),
            _ => SyncTestKit.Change(P, authUid, 2, new { updatedAt = Now(10) }),
        };

        var r = await PushOneAsync(u, change);

        Assert.True(r.Status == C.PushStatus.Rejected, kind);
        AssertResult(r, C.PushStatus.Rejected, C.ErrorCodes.Validation);
    }

    // ── User reward ──

    private static SyncChangeDto Reward(Guid uid, long rewardId = 1, string status = C.RewardStatus.Unclaimed, string? claimedAt = null, long rv = 1) =>
        SyncTestKit.Change(R, uid, rv, new { rewardId, status, unlockedAt = Now(-60), claimedAt });

    private async Task<List<UserLevelReward>> RewardsAsync(long userId)
    {
        await using var ctx = Kit.NewContext();
        return await ctx.UserLevelRewards.AsNoTracking().Where(r => r.UserId == userId).ToListAsync();
    }

    [Fact]
    public async Task Reward_Moi_Applied()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();

        AssertResult(await PushOneAsync(u, Reward(uid)), C.PushStatus.Applied);

        var row = Assert.Single(await RewardsAsync(u));
        Assert.Equal((uid, 1L, C.RewardStatus.Unclaimed, (DateTime?)null), (row.Uid, row.RewardId, row.Status, row.ClaimedAt));
    }

    [Fact]
    public async Task Reward_D3_ClaimedThang_ClaimedAtGiuBanCoGiaTri_KhongSoVersion()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        var claimedAt = DateTime.UtcNow.AddMinutes(-5);
        await PushOneAsync(u, Reward(uid, status: C.RewardStatus.Claimed, claimedAt: claimedAt.ToString("O"), rv: 2));
        var seqBefore = (await RewardsAsync(u))[0].SyncSeq;

        // Máy khác chưa nhận: unclaimed, version cao hơn ⇒ vẫn giữ claimed (D3), luôn APPLIED
        AssertResult(await PushOneAsync(u, Reward(uid, status: C.RewardStatus.Unclaimed, rv: 5)), C.PushStatus.Applied);

        var row = Assert.Single(await RewardsAsync(u));
        Assert.Equal((C.RewardStatus.Claimed, 5L), (row.Status, row.RowVersion));
        Assert.Equal(claimedAt, row.ClaimedAt!.Value, TimeSpan.FromMilliseconds(1));
        Assert.True(row.SyncSeq > seqBefore, "phải có seq mới để máy gửi pull lại bản claimed");
    }

    [Fact]
    public async Task Reward_CungReward_KhacUid_GopVaoDongCu()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var first = Guid.NewGuid();
        await PushOneAsync(u, Reward(first));

        // Máy B mở cùng reward 1 khi offline, uid riêng
        AssertResult(await PushOneAsync(u, Reward(Guid.NewGuid(), status: C.RewardStatus.Claimed, claimedAt: Now())), C.PushStatus.Applied);

        var row = Assert.Single(await RewardsAsync(u)); // không tạo dòng mới
        Assert.Equal((first, C.RewardStatus.Claimed), (row.Uid, row.Status));
        Assert.NotNull(row.ClaimedAt);
    }

    [Fact]
    public async Task Reward_Sai_Rejected_UidNguoiKhac_Forbidden()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (other, _) = await Kit.CreateUserAsync();
        var uid = Guid.NewGuid();
        await PushOneAsync(u, Reward(uid));

        AssertResult(await PushOneAsync(u, Reward(Guid.NewGuid(), rewardId: 99999)), C.PushStatus.Rejected, C.ErrorCodes.Validation);
        AssertResult(await PushOneAsync(u, Reward(Guid.NewGuid(), rewardId: 2, status: "used")), C.PushStatus.Rejected, C.ErrorCodes.Validation);
        AssertResult(await PushOneAsync(u, Reward(uid, rewardId: 2)), C.PushStatus.Rejected, C.ErrorCodes.Validation); // đổi reward của uid
        AssertResult(await PushOneAsync(other, Reward(uid, status: C.RewardStatus.Claimed)), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);

        Assert.Equal(C.RewardStatus.Unclaimed, Assert.Single(await RewardsAsync(u)).Status);
        Assert.Empty(await RewardsAsync(other));
    }

    // ── Notification ──

    private async Task<(Guid Uid, long Id)> SeedNotificationAsync(long userId)
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        var id = await NotificationAsync(c, userId);
        return ((Guid)(await ScalarAsync(c, $"SELECT uid FROM notifications WHERE notification_id = {id}"))!, id);
    }

    private static SyncChangeDto Notif(Guid uid, bool isRead, long rv = 2, string title = "Tiêu đề app sửa") =>
        SyncTestKit.Change(N, uid, rv, new { type = C.NotificationType.Reminder, title, body = "…", createdAt = Now(-60), isRead });

    private async Task<Notification> NotifAsync(Guid uid)
    {
        await using var ctx = Kit.NewContext();
        return await ctx.Notifications.AsNoTracking().SingleAsync(n => n.Uid == uid);
    }

    [Fact]
    public async Task Notif_DaDoc_GhiTrue_BoQuaFieldKhac()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (uid, _) = await SeedNotificationAsync(u);
        var before = await NotifAsync(uid);

        AssertResult(await PushOneAsync(u, Notif(uid, isRead: true)), C.PushStatus.Applied);

        var after = await NotifAsync(uid);
        Assert.Equal((true, 2L, before.Title, before.Body, before.Type), (after.IsRead, after.RowVersion, after.Title, after.Body, after.Type));
    }

    [Fact]
    public async Task Notif_D3_DaDocKhongBiDatLai_VaCham()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (uid, _) = await SeedNotificationAsync(u);
        await PushOneAsync(u, Notif(uid, isRead: true, rv: 2));
        var seqBefore = (await NotifAsync(uid)).SyncSeq;

        AssertResult(await PushOneAsync(u, Notif(uid, isRead: false, rv: 7)), C.PushStatus.Applied);

        var after = await NotifAsync(uid);
        Assert.Equal((true, 7L), (after.IsRead, after.RowVersion));
        Assert.True(after.SyncSeq > seqBefore);
    }

    [Fact]
    public async Task Notif_KhongCo_Ignored_Xoa_Rejected_NguoiKhac_Forbidden()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var (other, _) = await Kit.CreateUserAsync();
        var (uid, _) = await SeedNotificationAsync(u);
        var unknown = Guid.NewGuid();

        AssertResult(await PushOneAsync(u, Notif(unknown, isRead: true)), C.PushStatus.Ignored); // app không tạo thông báo
        AssertResult(await PushOneAsync(u, SyncTestKit.Delete(N, uid, 3)), C.PushStatus.Rejected, C.ErrorCodes.Validation);
        AssertResult(await PushOneAsync(other, Notif(uid, isRead: true)), C.PushStatus.Rejected, C.ErrorCodes.Forbidden);

        await using var ctx = Kit.NewContext();
        Assert.False(await ctx.Notifications.AnyAsync(n => n.Uid == unknown));
        var row = await NotifAsync(uid);
        Assert.Equal((false, false), (row.IsRead, row.IsDeleted));
    }
}
