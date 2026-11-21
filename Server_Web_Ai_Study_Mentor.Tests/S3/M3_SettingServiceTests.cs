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
        Assert.Equal(19, dto.Settings.Count); // 13 khóa seed + 6 khóa ghép
        Assert.Equal(12, dto.Settings.Keys.Count(k => k.StartsWith("ai."))); // 3 vị trí × 4 khóa
        foreach (var slot in C.SettingKeys.AiSlots)
            foreach (var suffix in new[] { "provider", "model", "base_url", "api_key" })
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
    public Task GhepAi_TuAiModels_KhongLoGia() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        await ExecAsync(c, "UPDATE ai_models SET api_key = 'k-primary' WHERE provider = 'deepseek' AND model = 'deepseek-v4.1-flash'");

        var s = (await Service(ctx).GetConfigAsync(await UserAsync(c), null)).Settings!;

        Assert.Equal("https://api.vilao.ai/v1", s["ai.primary_base_url"].GetString());
        Assert.Equal("k-primary", s["ai.primary_api_key"].GetString());
        Assert.Equal("", s["ai.fallback_api_key"].GetString());
        Assert.DoesNotContain(s.Keys, k => k.Contains("price"));
    });

    [Fact]
    public Task GhepAi_KhongTimThay_ChuoiRong() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        await ExecAsync(c, "UPDATE app_settings SET setting_value = '\"model-la\"' WHERE setting_key = 'ai.image_model'");

        var s = (await Service(ctx).GetConfigAsync(await UserAsync(c), null)).Settings!;

        Assert.Equal("", s["ai.image_base_url"].GetString());
        Assert.Equal("", s["ai.image_api_key"].GetString());
        Assert.Equal("https://api.vilao.ai/v1", s["ai.primary_base_url"].GetString()); // vị trí khác không ảnh hưởng
    });

    [Fact]
    public Task SuaAiModels_VersionTang_BaseUrlMoi() => fx.Db.ExecInRollbackAsync(async (c, ctx) =>
    {
        var u = await UserAsync(c);
        var before = await Service(ctx).GetConfigAsync(u, null);

        await ExecAsync(c, "UPDATE ai_models SET base_url = 'https://moi.vn/v1' WHERE provider = 'deepseek'");
        var after = await Service(ctx).GetConfigAsync(u, before.Version);

        Assert.True(after.Changed);
        Assert.True(after.Version > before.Version);
        Assert.Equal("https://moi.vn/v1", after.Settings!["ai.primary_base_url"].GetString());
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
