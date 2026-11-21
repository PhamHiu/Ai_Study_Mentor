using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Repositories;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

namespace Server_Web_Ai_Study_Mentor.Tests.S4;

/// <summary>S4-M1 — <c>IUnitOfWork</c>: <c>ExecuteForUserAsync&lt;T&gt;</c> + <c>ClearChanges</c> (kế hoạch S4.1, S4.2; 11 Mục 2.4).</summary>
[Trait("Module", "S4-M1")]
[Trait("Task", "S4-M1-T1")]
public class M1_UnitOfWorkTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private SyncTestKit Kit => new(fx.Db);

    private static AppSetting Setting(string key) => new() { SettingKey = key, SettingValue = "1", UpdatedAt = DateTime.UtcNow };

    private async Task<bool> ExistsAsync(string key)
    {
        await using var ctx = Kit.NewContext();
        return await ctx.AppSettings.AnyAsync(s => s.SettingKey == key);
    }

    [Fact]
    public async Task ExecuteForUserT_TraGiaTri_VaCommit()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var key = $"test.{Guid.NewGuid():N}";
        await using var ctx = Kit.NewContext();
        var uow = new UnitOfWork(ctx);

        var result = await uow.ExecuteForUserAsync(u, async () =>
        {
            ctx.AppSettings.Add(Setting(key));
            await uow.SaveChangesAsync();
            return 42;
        });

        Assert.Equal(42, result);
        Assert.True(await ExistsAsync(key));
    }

    [Fact]
    public async Task ExecuteForUserT_NemLoi_Rollback()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var key = $"test.{Guid.NewGuid():N}";
        await using var ctx = Kit.NewContext();
        var uow = new UnitOfWork(ctx);

        await Assert.ThrowsAsync<InvalidOperationException>(() => uow.ExecuteForUserAsync<int>(u, async () =>
        {
            ctx.AppSettings.Add(Setting(key));
            await uow.SaveChangesAsync();
            throw new InvalidOperationException("lỗi giả");
        }));

        Assert.False(await ExistsAsync(key));
    }

    [Fact]
    public async Task ClearChanges_BoThayDoiDo()
    {
        var key = $"test.{Guid.NewGuid():N}";
        await using var ctx = Kit.NewContext();
        var uow = new UnitOfWork(ctx);
        ctx.AppSettings.Add(Setting(key));

        uow.ClearChanges();

        Assert.Equal(0, await uow.SaveChangesAsync());
        Assert.False(await ExistsAsync(key));
    }

    [Fact]
    public async Task ExecuteForUser_CungUser_ChayLanLuot()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var order = new List<string>();
        var firstHasLock = new TaskCompletionSource();

        async Task Run(string name, Task? waitBeforeStart, int holdMs, TaskCompletionSource? signal)
        {
            if (waitBeforeStart != null) await waitBeforeStart;
            await using var ctx = Kit.NewContext();
            await new UnitOfWork(ctx).ExecuteForUserAsync(u, async () =>
            {
                signal?.SetResult();
                lock (order) order.Add(name + ":vào");
                await Task.Delay(holdMs);
                lock (order) order.Add(name + ":ra");
            });
        }

        // Lệnh 1 giữ khóa 500ms; lệnh 2 bắt đầu khi lệnh 1 đã có khóa ⇒ phải chờ lệnh 1 commit
        await Task.WhenAll(Run("1", null, 500, firstHasLock), Run("2", firstHasLock.Task, 0, null));

        Assert.Equal(["1:vào", "1:ra", "2:vào", "2:ra"], order);
    }
}
