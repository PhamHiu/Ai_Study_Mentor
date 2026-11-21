using System.Text.Json;

namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>S2-M0-T2 — hạ tầng test JSON (cấu hình giống ASP.NET) + bộ đọc file Kotlin của app.</summary>
[Trait("Module", "S2-M0")]
[Trait("Task", "S2-M0-T2")]
public class InfrastructureS2Tests
{
    private record Mau(string TenField, int SoLuong);

    [Fact]
    public void Json_DungCauHinhCuaAspNet()
    {
        // AddControllersWithViews dùng JsonSerializerDefaults.Web
        var web = JsonSerializerOptions.Web;
        Assert.Equal(web.PropertyNamingPolicy, TestJson.Options.PropertyNamingPolicy);
        Assert.Equal(web.PropertyNameCaseInsensitive, TestJson.Options.PropertyNameCaseInsensitive);
        Assert.Equal(web.NumberHandling, TestJson.Options.NumberHandling);

        var node = TestJson.SerializeToNode(new Mau("a", 2));
        Assert.Equal("a", (string?)node["tenField"]);
        Assert.Equal(2, (int?)node["soLuong"]);

        var docLai = TestJson.Deserialize<Mau>("""{"TENFIELD":"b","soLuong":3}""");
        Assert.Equal(new Mau("b", 3), docLai);
    }

    [Fact]
    public void RepoPaths_TimThayThuMucApp()
    {
        var root = RepoPaths.AppSourceRoot;

        Assert.True(Directory.Exists(root), root);
        Assert.EndsWith(Path.Combine("App_Ai_Study_Mentor", "app", "src", "main", "java", "com", "aistudymentor"), root);
        Assert.True(File.Exists(Path.Combine(root, "utils", "AppConstants.kt")));
    }

    [Fact]
    public void KotlinDto_DocDuocLopMau()
    {
        var classes = KotlinSource.ReadClasses("data/remote/dto/account/UpdateFcmTokenRequestDto.kt");

        var c = Assert.Single(classes);
        Assert.Equal("UpdateFcmTokenRequestDto", c.Name);
        var f = Assert.Single(c.Fields);
        Assert.Equal(new KotlinField("fcmToken", "String", Nullable: false, Default: null), f);
        Assert.False(f.HasDefault);
    }

    [Fact]
    public void KotlinDto_DocDuocNullDefaultVaLopLong()
    {
        var leaderboard = KotlinSource.ReadClasses("data/remote/dto/gamification/LeaderboardDto.kt");
        Assert.Equal(["LeaderboardDto", "LeaderboardDto.EntryDto"], leaderboard.Select(c => c.Name).Order());

        var outer = leaderboard.Single(c => c.Name == "LeaderboardDto");
        Assert.Equal(["weekStart", "weekEnd", "entries", "myEntry"], outer.Fields.Select(f => f.Name));
        Assert.Equal("List<EntryDto>", outer.Field("entries").Type);
        var myEntry = outer.Field("myEntry");
        Assert.True(myEntry.Nullable);
        Assert.False(myEntry.HasDefault);
        Assert.Equal("EntryDto", myEntry.Type);

        var entry = leaderboard.Single(c => c.Name == "LeaderboardDto.EntryDto");
        Assert.Equal(new KotlinField("weeklyXp", "Long", false, null), entry.Field("weeklyXp"));

        var reward = Assert.Single(KotlinSource.ReadClasses("data/remote/dto/config/LevelRewardDto.kt"));
        Assert.Equal(new KotlinField("description", "String", Nullable: true, Default: "null"), reward.Field("description"));
        Assert.True(reward.Field("description").HasDefault);
    }

    [Fact]
    public void KotlinConst_DocDuocObject()
    {
        var syncEntity = KotlinSource.ReadObject("utils/AppConstants.kt", "SyncEntity");
        Assert.Equal("profile", syncEntity.Consts["PROFILE"]);
        Assert.Equal(
            ["profile", "conversation", "message", "game", "attempt", "xp", "ai_usage", "user_reward", "notification", "feedback"],
            syncEntity.Lists["ORDER"]);

        var sync = KotlinSource.ReadObject("utils/AppConstants.kt", "Sync");
        Assert.Equal("100", sync.Consts["PUSH_BATCH"]);
    }
}
