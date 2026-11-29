using System.Text.Json;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.Repositories;
using Server_Web_Ai_Study_Mentor.Services;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S3;

/// <summary>S3-M3 — <c>SettingService.GetConfigAsync</c> (05 Mục 5.7): version, lọc khóa, ghép AI, rewards, latestSeq.</summary>
[Collection("seeded-db")]
[Trait("Module", "S3-M3")]
[Trait("Task", "S3-M3-T1")]
public class M3_SettingServiceTests(SeededDbFixture fx)
{
    private static SettingService Service(MentorDbContext ctx) => new(new SettingRepository(ctx), new SyncStatsRepository(ctx));

    private static Task<long> VersionAsync(Npgsql.NpgsqlConnection c) =>
        LongAsync(c, "SELECT setting_value::bigint FROM app_settings WHERE setting_key = 'config.version'");

    [Fact]
    public Task KhongGuiVersion_ChangedTrue_DuSettings() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        var dto = await Service(ctx).GetConfigAsync(await UserAsync(c), null);

        Assert.True(dto.Changed);
        Assert.Equal(await VersionAsync(c), dto.Version);
        Assert.NotNull(dto.Settings);
        // SA-M6 (29/11, AI qua server): không ghép _base_url / _api_key nữa ⇒ 13 khóa seed (trước: 19)
        Assert.Equal(13, dto.Settings.Count);
        Assert.Equal(6, dto.Settings.Keys.Count(k => k.StartsWith("ai."))); // 3 vị trí × (provider, model)
        foreach (var slot in C.SettingKeys.AiSlots)
            foreach (var suffix in new[] { "provider", "model" })
                Assert.Contains($"ai.{slot}_{suffix}", dto.Settings.Keys);
        Assert.DoesNotContain(C.SettingKeys.ConfigVersion, dto.Settings.Keys);
    });

    [Fact]
    public Task GiaTriGiuKieuJson() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        var s = (await Service(ctx).GetConfigAsync(await UserAsync(c), null)).Settings!;

        Assert.Equal(JsonValueKind.Number, s["quota.chat_per_day"].ValueKind);
        Assert.Equal(30, s["quota.chat_per_day"].GetInt32());
        Assert.Equal("deepseek", s["ai.primary_provider"].GetString());
        Assert.Equal("[100,250,500,1000]", JsonSerializer.Serialize(s["xp.level_thresholds"]));
    });

    [Fact]
    public Task KhoaAi_KhongXuongApp() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        // SA-M6 (thay GhepAi_*): khóa AI chỉ server cầm (POST /ai/*) ⇒ /config không lộ khóa, base_url, giá
        await ExecAsync(c, "UPDATE ai_models SET api_key = 'k-primary' WHERE provider = 'deepseek' AND model = 'deepseek-v4.1-flash'");

        var s = (await Service(ctx).GetConfigAsync(await UserAsync(c), null)).Settings!;

        Assert.DoesNotContain(s.Keys, k => k.EndsWith("_api_key") || k.EndsWith("_base_url") || k.Contains("price"));
        Assert.DoesNotContain(s.Values, v => v.ToString().Contains("k-primary"));
    });

    [Fact]
    public Task SuaAiModels_VersionVanTang() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        // Trigger 03 vẫn tăng config.version khi sửa ai_models (vô hại: app tải lại cấu hình)
        var u = await UserAsync(c);
        var before = await Service(ctx).GetConfigAsync(u, null);

        await ExecAsync(c, "UPDATE ai_models SET base_url = 'https://moi.vn/v1' WHERE provider = 'deepseek'");
        var after = await Service(ctx).GetConfigAsync(u, before.Version);

        Assert.True(after.Changed);
        Assert.True(after.Version > before.Version);
    });

    [Fact]
    public Task DungVersion_ChangedFalse_SettingsRewardsNull() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        var current = await VersionAsync(c);

        var dto = await Service(ctx).GetConfigAsync(await UserAsync(c), current);

        Assert.False(dto.Changed);
        Assert.Equal(current, dto.Version);
        Assert.Null(dto.Settings);
        Assert.Null(dto.Rewards);
        Assert.Equal(C.SyncEntity.Order, dto.LatestSeq.Keys);
    });

    [Theory]
    [InlineData(-1)]  // app có bản cũ
    [InlineData(100)] // app có số lớn hơn (vd DB bị dựng lại) ⇒ vẫn phải gửi đủ
    public Task VersionKhac_ChangedTrue(long delta) => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        var dto = await Service(ctx).GetConfigAsync(await UserAsync(c), await VersionAsync(c) + delta);

        Assert.True(dto.Changed);
        Assert.NotNull(dto.Settings);
        Assert.NotNull(dto.Rewards);
    });

    [Fact]
    public Task Rewards_DuVaDungField() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        var rewards = (await Service(ctx).GetConfigAsync(await UserAsync(c), null)).Rewards!;

        Assert.Equal([1L, 2L, 3L, 4L, 5L], rewards.Select(r => r.RewardId));
        var owl = rewards[0];
        Assert.Equal((2, "Avatar Cú mèo", "avatar", "avatar_owl"), (owl.LevelRequired, owl.RewardName, owl.RewardType, owl.RewardValue));
        Assert.Equal("Ảnh đại diện cú mèo chăm học", owl.Description);
        Assert.Null(rewards[3].Description);
    });

    [Fact]
    public Task LatestSeq_LaCuaUser() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        var u = await UserAsync(c);
        var conv = await ConversationAsync(c, u);
        var seq = await LongAsync(c, $"SELECT sync_seq FROM conversations WHERE conversation_id = {conv}");

        var dto = await Service(ctx).GetConfigAsync(u, null);

        Assert.Equal(seq, dto.LatestSeq[C.SyncEntity.Conversation]);
    });
}
