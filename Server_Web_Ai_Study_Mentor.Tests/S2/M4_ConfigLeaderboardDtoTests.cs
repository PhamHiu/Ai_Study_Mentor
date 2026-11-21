using System.Text.Json;
using System.Text.Json.Nodes;
using Server_Web_Ai_Study_Mentor.DTOs.Config;
using Server_Web_Ai_Study_Mentor.DTOs.Gamification;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S2;

/// <summary>S2-M4 — DTO <c>GET /config</c> (05 Mục 5.7) + <c>GET /leaderboard</c> (05 Mục 5.8). Server ghi ⇒ app đọc.</summary>
[Trait("Module", "S2-M4")]
[Trait("Task", "S2-M4-T1")]
public class M4_ConfigLeaderboardDtoTests
{
    private static void AssertKeys(JsonNode node, params string[] expected) =>
        Assert.Equal(expected.Order(), node.AsObject().Select(p => p.Key).Order());

    private static Dictionary<string, long> LatestSeq() => C.SyncEntity.Order.ToDictionary(e => e, _ => 7L);

    [Fact]
    public void ConfigResponse_Changed_GhiDu()
    {
        var settings = new Dictionary<string, JsonElement>
        {
            ["quota.chat_per_day"] = JsonSerializer.SerializeToElement(30),
            ["ai.primary_provider"] = JsonSerializer.SerializeToElement("deepseek"),
            ["xp.level_thresholds"] = JsonSerializer.SerializeToElement(new[] { 100, 250 }),
        };
        var dto = new ConfigResponseDto(true, 13, LatestSeq(), settings,
            [new LevelRewardDto(1, 2, "Avatar Cú mèo", "avatar", RewardValue: "owl")]);

        var node = TestJson.SerializeToNode(dto);

        AssertKeys(node, "changed", "version", "settings", "rewards", "latestSeq");
        Assert.True((bool?)node["changed"]);
        Assert.Equal(13L, (long?)node["version"]);
        // giá trị setting giữ nguyên kiểu JSON, khóa giữ nguyên (không đổi sang camelCase)
        Assert.Equal(30, (int?)node["settings"]!["quota.chat_per_day"]);
        Assert.Equal("deepseek", (string?)node["settings"]!["ai.primary_provider"]);
        Assert.Equal("[100,250]", node["settings"]!["xp.level_thresholds"]!.ToJsonString());
        Assert.Equal("owl", (string?)node["rewards"]![0]!["rewardValue"]);
        var seq = node["latestSeq"]!.AsObject();
        Assert.Equal(C.SyncEntity.Order, seq.Select(p => p.Key));
        Assert.Equal(7L, (long?)seq["ai_usage"]);
    }

    [Fact]
    public void ConfigResponse_KhongDoi_SettingsRewardsNull()
    {
        var node = TestJson.SerializeToNode(new ConfigResponseDto(false, 13, LatestSeq()));

        Assert.False((bool?)node["changed"]);
        Assert.Null(node["settings"]);
        Assert.Null(node["rewards"]);
        Assert.Equal(10, node["latestSeq"]!.AsObject().Count);
    }

    [Fact]
    public void LevelRewardDto_GhiJson_DungTen()
    {
        var node = TestJson.SerializeToNode(new LevelRewardDto(1, 2, "Avatar", "avatar", "Mô tả", "owl"));

        AssertKeys(node, "rewardId", "levelRequired", "rewardName", "description", "rewardType", "rewardValue");
        Assert.Equal(1L, (long?)node["rewardId"]);
        Assert.Equal(2, (int?)node["levelRequired"]);
    }

    [Fact]
    public void Leaderboard_GhiJson_DungTen()
    {
        var entry = new LeaderboardEntryDto("u1", "An", null, 1, 120, 3);
        var node = TestJson.SerializeToNode(new LeaderboardDto("2026-11-16T00:00:00.0000000Z", "2026-11-23T00:00:00.0000000Z", [entry], MyEntry: null));

        AssertKeys(node, "weekStart", "weekEnd", "entries", "myEntry");
        Assert.Null(node["myEntry"]);
        var e = node["entries"]![0]!;
        AssertKeys(e, "userUid", "displayName", "urlAvt", "rank", "weeklyXp", "level");
        Assert.Equal(120L, (long?)e["weeklyXp"]);

        var coMy = TestJson.SerializeToNode(new LeaderboardDto("a", "b", [], entry));
        Assert.Equal("u1", (string?)coMy["myEntry"]!["userUid"]);
    }
}
