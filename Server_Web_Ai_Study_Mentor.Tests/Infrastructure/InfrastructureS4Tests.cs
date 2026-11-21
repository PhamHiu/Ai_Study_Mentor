using System.Text.Json;
using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;

namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>S4-M0-T2 — hạ tầng test push: DB riêng / lớp, user riêng / test, context mới / thao tác.</summary>
[Trait("Module", "S4-M0")]
[Trait("Task", "S4-M0-T2")]
public class InfrastructureS4Tests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private SyncTestKit Kit => new(fx.Db);

    [Fact]
    public async Task SyncTestKit_TaoUser_CoAuthUid()
    {
        var (userId, authUid) = await Kit.CreateUserAsync();

        await using var c = await fx.Db.OpenConnectionAsync();
        Assert.Equal(1, await LongAsync(c, $"SELECT count(*) FROM users WHERE user_id = {userId} AND auth_user_id = '{authUid}'"));
        var (other, _) = await Kit.CreateUserAsync();
        Assert.NotEqual(userId, other); // mỗi test 1 user riêng
    }

    [Fact]
    public void SyncTestKit_Change_DungJson()
    {
        var uid = Guid.NewGuid();
        var change = SyncTestKit.Change("feedback", uid, 2, new { category = "bug", content = "Lỗi", createdAt = "2026-11-22T00:00:00Z" });

        Assert.Equal(("feedback", uid.ToString(), 2L, false), (change.Entity, change.Uid, change.RowVersion, change.Deleted));
        Assert.Equal(JsonValueKind.Object, change.Data.ValueKind);
        Assert.Equal("bug", change.Data.GetProperty("category").GetString());

        var del = SyncTestKit.Delete("feedback", uid, 3);
        Assert.True(del.Deleted);
        Assert.Equal("{}", del.Data.GetRawText());
    }

    [Fact]
    public async Task SyncTestKit_ContextMoi_ThayDuLieuDaCommit()
    {
        var key = $"test.s4_{Guid.NewGuid():N}";
        await using (var a = Kit.NewContext())
        {
            a.AppSettings.Add(new AppSetting { SettingKey = key, SettingValue = "1", UpdatedAt = DateTime.UtcNow });
            await a.SaveChangesAsync();
        }
        await using var b = Kit.NewContext();
        Assert.True(await b.AppSettings.AnyAsync(s => s.SettingKey == key));
    }
}
