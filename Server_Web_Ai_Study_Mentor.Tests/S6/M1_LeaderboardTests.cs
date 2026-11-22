using Server_Web_Ai_Study_Mentor.DTOs.Gamification;
using Server_Web_Ai_Study_Mentor.Repositories;
using Server_Web_Ai_Study_Mentor.Services;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;

namespace Server_Web_Ai_Study_Mentor.Tests.S6;

/// <summary>
/// S6-M1 — bảng xếp hạng tuần (05 Mục 5.8): tuần thứ Hai 00:00 → thứ Hai kế theo giờ VN (UTC+7), top 50, hạng của tôi.
/// Người dùng chốt 22/11: ẩn user bị khóa · ngang hạng ⇒ XP giảm, level cao hơn, rồi user_id (hạng liên tiếp).
/// Mỗi test dùng 1 tuần riêng (năm 2030) ⇒ XP của test khác cùng DB không ảnh hưởng.
/// </summary>
[Trait("Module", "S6-M1")]
[Trait("Task", "S6-M1-T1")]
public class M1_LeaderboardTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private SyncTestKit Kit => new(fx.Db);

    private sealed class FixedTime(DateTimeOffset now) : TimeProvider
    {
        public override DateTimeOffset GetUtcNow() => now;
    }

    /// <summary>Thứ Hai 00:00 giờ VN của tuần thứ <paramref name="week"/> (tính từ 07/01/2030) — dạng UTC (= CN 17:00 UTC).</summary>
    private static DateTime WeekStartUtc(int week) => new DateTime(2030, 1, 6, 17, 0, 0, DateTimeKind.Utc).AddDays(7 * week);

    private async Task<LeaderboardDto> BoardAsync(long userId, DateTime nowUtc)
    {
        await using var ctx = Kit.NewContext();
        return await new GamificationService(new LeaderboardRepository(ctx), new FixedTime(nowUtc)).GetLeaderboardAsync(userId);
    }

    private async Task XpAsync(long userId, int amount, DateTime createdAtUtc, bool deleted = false)
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        await ExecAsync(c, "INSERT INTO xp_ledger (user_id, uid, source_type, source_ref_uid, xp_amount, created_at, is_deleted) " +
                           $"VALUES ({userId}, gen_random_uuid(), 'quiz', gen_random_uuid(), {amount}, '{createdAtUtc:O}', {(deleted ? "true" : "false")})");
    }

    private async Task SqlAsync(string sql)
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        await ExecAsync(c, sql);
    }

    public static TheoryData<string, string> Tuan => new()
    {
        { "2030-01-06T17:00:00Z", "2030-01-06T17:00:00.0000000Z" }, // thứ Hai 00:00 VN ⇒ tuần mới
        { "2030-01-06T16:59:59Z", "2029-12-30T17:00:00.0000000Z" }, // CN 23:59:59 VN ⇒ vẫn tuần trước
        { "2030-01-09T05:00:00Z", "2030-01-06T17:00:00.0000000Z" }, // thứ Tư 12:00 VN
        { "2030-01-13T16:59:59Z", "2030-01-06T17:00:00.0000000Z" }, // CN 23:59:59 VN cuối tuần
    };

    [Theory]
    [MemberData(nameof(Tuan))]
    public async Task Tuan_TheoGioVN_TraUtcIso(string nowUtc, string expectedStart)
    {
        var (u, _) = await Kit.CreateUserAsync();

        var board = await BoardAsync(u, DateTime.Parse(nowUtc, null, System.Globalization.DateTimeStyles.AdjustToUniversal));

        Assert.Equal(expectedStart, board.WeekStart);
        Assert.Equal(DateTime.Parse(expectedStart).ToUniversalTime().AddDays(7).ToString("O"), board.WeekEnd);
    }

    [Fact]
    public async Task ChiTinhXpTrongTuan_BoDongDaXoa()
    {
        var start = WeekStartUtc(1);
        var (u, _) = await Kit.CreateUserAsync();
        await XpAsync(u, 30, start);                   // đúng 00:00 thứ Hai ⇒ tính
        await XpAsync(u, 50, start.AddSeconds(-1));    // tuần trước
        await XpAsync(u, 20, start.AddDays(1), deleted: true);
        await XpAsync(u, 40, start.AddDays(7));        // tuần sau

        var board = await BoardAsync(u, start.AddDays(2));

        var me = Assert.Single(board.Entries);
        Assert.Equal((30L, 1), (me.WeeklyXp, me.Rank));
        Assert.Equal(me, board.MyEntry);
    }

    [Fact]
    public async Task XepHang_XpGiam_CungXpThiLevelCao_RoiUserIdNho()
    {
        var start = WeekStartUtc(2);
        var (a, authA) = await Kit.CreateUserAsync();
        var (b, authB) = await Kit.CreateUserAsync();
        var (c, authC) = await Kit.CreateUserAsync();
        var (d, authD) = await Kit.CreateUserAsync();
        await SqlAsync($"UPDATE users SET level = CASE user_id WHEN {b} THEN 5 ELSE 2 END WHERE user_id IN ({a}, {b}, {c}, {d})");
        foreach (var (user, xp) in new[] { (a, 50), (b, 50), (c, 50), (d, 70) }) await XpAsync(user, xp, start.AddHours(1));

        var board = await BoardAsync(a, start.AddDays(1));

        // d (70) ⇒ b (50, lv5) ⇒ a, c (50, lv2 — user_id nhỏ trước); hạng liên tiếp
        Assert.Equal(new[] { authD, authB, authA, authC }.Select(x => x.ToString()), board.Entries.Select(e => e.UserUid));
        Assert.Equal([1, 2, 3, 4], board.Entries.Select(e => e.Rank));
        Assert.Equal(3, board.MyEntry!.Rank);
    }

    [Fact]
    public async Task Top50_MyEntryNgoaiTop_VanCoHang()
    {
        var start = WeekStartUtc(3);
        var users = new List<long>();
        for (var i = 0; i < 55; i++)
        {
            var (u, _) = await Kit.CreateUserAsync();
            users.Add(u);
            await XpAsync(u, 100 + i, start.AddMinutes(i)); // user cuối XP cao nhất
        }

        var board = await BoardAsync(users[0], start.AddDays(3)); // user[0] XP thấp nhất ⇒ hạng 55

        Assert.Equal(50, board.Entries.Count);
        Assert.Equal(Enumerable.Range(1, 50), board.Entries.Select(e => e.Rank));
        Assert.Equal(154L, board.Entries[0].WeeklyXp);
        Assert.Equal((55, 100L), (board.MyEntry!.Rank, board.MyEntry.WeeklyXp));
    }

    [Fact]
    public async Task MyEntry_KhongCoXpTuan_Null()
    {
        var start = WeekStartUtc(4);
        var (other, _) = await Kit.CreateUserAsync();
        var (me, _) = await Kit.CreateUserAsync();
        await XpAsync(other, 10, start.AddHours(2));

        var board = await BoardAsync(me, start.AddDays(1));

        Assert.Single(board.Entries);
        Assert.Null(board.MyEntry);
    }

    [Fact]
    public async Task Entry_DungField()
    {
        var start = WeekStartUtc(5);
        var (u, authUid) = await Kit.CreateUserAsync();
        await SqlAsync($"UPDATE users SET display_name = 'Châu', url_avt = 'avatar_owl', level = 6 WHERE user_id = {u}");
        await XpAsync(u, 15, start.AddHours(3));
        await XpAsync(u, 25, start.AddDays(6).AddHours(23)); // CN 23:00 UTC+7 cuối tuần ⇒ vẫn trong tuần

        var e = Assert.Single((await BoardAsync(u, start.AddDays(6))).Entries);

        Assert.Equal((authUid.ToString(), "Châu", "avatar_owl", 6, 40L, 1), (e.UserUid, e.DisplayName, e.UrlAvt, e.Level, e.WeeklyXp, e.Rank));
    }

    [Fact]
    public async Task UserBiKhoa_KhongXuatHien_HangDonLen()
    {
        var start = WeekStartUtc(6);
        var (locked, _) = await Kit.CreateUserAsync();
        var (active, _) = await Kit.CreateUserAsync();
        await XpAsync(locked, 99, start.AddHours(1));
        await XpAsync(active, 10, start.AddHours(1));
        await SqlAsync($"UPDATE users SET status = 'locked' WHERE user_id = {locked}");

        var board = await BoardAsync(active, start.AddDays(1));

        var e = Assert.Single(board.Entries);
        Assert.Equal((10L, 1), (e.WeeklyXp, e.Rank));
        Assert.Equal(1, board.MyEntry!.Rank);
    }
}
