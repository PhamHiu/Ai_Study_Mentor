using Server_Web_Ai_Study_Mentor.Repositories;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S3;

/// <summary>S3-M1 — <c>SettingRepository</c>: đọc <c>app_settings</c>, <c>ai_models</c>, <c>level_rewards</c> (05 Mục 5.7).</summary>
[Collection("seeded-db")]
[Trait("Module", "S3-M1")]
[Trait("Task", "S3-M1-T1")]
public class M1_SettingRepositoryTests(SeededDbFixture fx)
{
    [Fact]
    public Task GetAppSettings_ChiKhoaCoTienToApp() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        await ExecAsync(c, "INSERT INTO app_settings (setting_key, setting_value) VALUES ('admin.x', '1')");

        var rows = await new SettingRepository(ctx).GetAppSettingsAsync(C.SettingKeys.AppPrefixes);
        var keys = rows.Select(r => r.SettingKey).ToList();

        Assert.Equal(13, keys.Count); // 13 khóa seed có tiền tố app (02_seed_data.sql)
        Assert.All(keys, k => Assert.Contains(C.SettingKeys.AppPrefixes, p => k.StartsWith(p)));
        Assert.DoesNotContain(C.SettingKeys.ConfigVersion, keys);
        Assert.DoesNotContain("admin.x", keys);
        // jsonb giữ nguyên chữ JSON (chuỗi còn dấu nháy)
        Assert.Equal("\"deepseek\"", rows.Single(r => r.SettingKey == "ai.primary_provider").SettingValue);
    });

    [Fact]
    public Task GetConfigVersion_DocDuocSo_TangTheoTrigger() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        var repo = new SettingRepository(ctx);
        Assert.Equal(1, await repo.GetConfigVersionAsync());

        await ExecAsync(c, "UPDATE level_rewards SET reward_name = reward_name WHERE reward_id = 1");

        // nextval của sequence không bị rollback ⇒ test khác có thể đã đẩy số ⇒ chỉ kiểm "tăng"
        Assert.True(await repo.GetConfigVersionAsync() > 1);
    });

    [Fact]
    public Task GetLevelRewards_DuVaTheoThuTu() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        // reward cùng cấp 2 nhưng id lớn hơn ⇒ đứng sau reward 1
        await ExecAsync(c, "INSERT INTO level_rewards (reward_id, level_required, reward_name, reward_type, reward_value) " +
                           "VALUES (99, 2, 'Thêm', 'badge', 'badge_x')");

        var rewards = await new SettingRepository(ctx).GetLevelRewardsAsync();

        Assert.Equal([1L, 99L, 2L, 3L, 4L, 5L], rewards.Select(r => r.RewardId));
        Assert.Equal("avatar_owl", rewards[0].RewardValue);
        Assert.Null(rewards.Single(r => r.RewardId == 4).Description);
    });

    [Fact]
    public Task GetAiModels_DuCapProviderModel() => fx.Db.ExecInRollbackAsync(async (_, ctx) =>
    {
        var models = await new SettingRepository(ctx).GetAiModelsAsync();

        Assert.Equal(3, models.Count);
        var primary = models.Single(m => m.Provider == "deepseek" && m.Model == "deepseek-v4.1-flash");
        Assert.Equal("https://api.vilao.ai/v1", primary.BaseUrl);
        Assert.Equal("", primary.ApiKey);
    });
}
