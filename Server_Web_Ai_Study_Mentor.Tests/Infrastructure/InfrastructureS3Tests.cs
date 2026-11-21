using Microsoft.EntityFrameworkCore;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;

namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>S3-M0-T2 — DB đã seed (migrate ⇒ 01 ⇒ 02 ⇒ 03) + DbContext chạy chung transaction rollback.</summary>
[Collection("seeded-db")]
[Trait("Module", "S3-M0")]
[Trait("Task", "S3-M0-T2")]
public class InfrastructureS3Tests(SeededDbFixture fx)
{
    [Fact]
    public Task SeededDb_CoSeedVaTrigger() => fx.Db.ExecInRollbackAsync(async (c, _) =>
    {
        Assert.Equal(1, await LongAsync(c, "SELECT setting_value::bigint FROM app_settings WHERE setting_key = 'config.version'"));
        Assert.Equal(3, await LongAsync(c, "SELECT count(*) FROM ai_models"));
        Assert.Equal(5, await LongAsync(c, "SELECT count(*) FROM level_rewards"));
        // trigger 03 có mặt: sửa level_rewards ⇒ config.version tăng
        await ExecAsync(c, "UPDATE level_rewards SET reward_name = reward_name WHERE reward_id = 1");
        // nextval không bị rollback ⇒ test khác có thể đã đẩy sequence ⇒ chỉ kiểm "tăng"
        Assert.True(await LongAsync(c, "SELECT setting_value::bigint FROM app_settings WHERE setting_key = 'config.version'") > 1);
    });

    [Fact]
    public async Task Context_ChungTransaction_RollbackMat()
    {
        await fx.Db.ExecInRollbackAsync(async (c, ctx) =>
        {
            await ExecAsync(c, "INSERT INTO app_settings (setting_key, setting_value) VALUES ('test.s3_m0', '1')");
            // DbContext thấy dòng SQL vừa chèn (cùng kết nối + transaction)
            Assert.True(await ctx.AppSettings.AnyAsync(s => s.SettingKey == "test.s3_m0"));
        });
        await fx.Db.ExecInRollbackAsync(async (_, ctx) =>
            Assert.False(await ctx.AppSettings.AnyAsync(s => s.SettingKey == "test.s3_m0")));
    }
}
