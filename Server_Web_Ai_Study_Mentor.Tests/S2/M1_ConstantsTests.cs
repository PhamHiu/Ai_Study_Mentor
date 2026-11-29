using System.Text.RegularExpressions;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S2;

/// <summary>S2-M1 — hằng số server (<c>Helpers/AppConstants.cs</c>) giống hệt <c>utils/AppConstants.kt</c> của app.</summary>
[Trait("Module", "S2-M1")]
[Trait("Task", "S2-M1-T1")]
public class M1_ConstantsTests
{
    private const string KtFile = "utils/AppConstants.kt";

    private static KotlinObject Kt(string objectName) => KotlinSource.ReadObject(KtFile, objectName);

    [Fact]
    public void SyncEntity_KhopApp()
    {
        var kt = Kt("SyncEntity");

        Assert.Equal(kt.Lists["ORDER"], C.SyncEntity.Order);
        Assert.Equal(
            ["profile", "conversation", "message", "game", "attempt", "xp", "ai_usage", "user_reward", "notification", "feedback"],
            C.SyncEntity.Order);
        Assert.Equal(kt.Consts.Values.Order(), C.SyncEntity.All.Order());
    }

    [Fact]
    public void PushStatus_KhopApp()
    {
        Assert.Equal(Kt("PushStatus").Consts.Values.Order(), C.PushStatus.All.Order());
        Assert.Equal(["APPLIED", "IGNORED", "RETRY", "REJECTED"], C.PushStatus.All);
    }

    [Fact]
    public void ErrorCodes_KhopApp()
    {
        var app = Kt("ErrorCode").Consts.Values.ToHashSet();
        string[] server =
        [
            C.ErrorCodes.Validation, C.ErrorCodes.Forbidden, C.ErrorCodes.AccountLocked,
            C.ErrorCodes.ParentMissing, C.ErrorCodes.Server,
        ];

        Assert.All(server, code => Assert.Contains(code, app));
    }

    [Fact]
    public void Sync_KhopApp()
    {
        var kt = Kt("Sync");

        Assert.Equal(C.Sync.PushBatch, int.Parse(kt.Consts["PUSH_BATCH"]));
        Assert.Equal(C.Sync.PullLimit, int.Parse(kt.Consts["PULL_LIMIT"]));
        Assert.Equal(100, C.Sync.PushBatch);
        Assert.Equal(200, C.Sync.PullLimit);
        // TOMBSTONE_DAYS phải GIỐNG nhau 2 bên (11 Mục 3.7): app dùng để quyết định tải lại toàn bộ + đối chiếu
        Assert.Equal(C.Sync.TombstoneDays, int.Parse(kt.Consts["TOMBSTONE_DAYS"]));
        Assert.Equal(30, C.Sync.TombstoneDays);
        // App không cần các hằng số dưới ⇒ chỉ kiểm server
        Assert.Equal(30, C.Sync.SyncLogDays);
        Assert.Equal(2, C.Sync.AiUsagePullDays);
        Assert.Equal(5, C.Sync.ClockSkewMinutes);
    }

    [Fact]
    public void RewardStatus_KhopApp()
    {
        Assert.Equal(Kt("RewardStatus").Consts.Values.Order(), C.RewardStatus.All.Order());
        Assert.Equal("unclaimed", C.RewardStatus.Unclaimed);
        Assert.Equal("claimed", C.RewardStatus.Claimed);

        Assert.True(C.RewardStatus.Rank(C.RewardStatus.Unclaimed) < C.RewardStatus.Rank(C.RewardStatus.Claimed));
        Assert.Equal(-1, C.RewardStatus.Rank("lạ"));
    }

    public static TheoryData<string, string[]> NhomGiaTri => new()
    {
        { "GameMode", C.GameMode.All },
        { "Difficulty", C.Difficulty.All },
        { "QuestionType", C.QuestionType.All },
        { "AttemptStatus", C.AttemptStatus.All },
        { "XpSourceType", C.XpSourceType.All },
        { "AiFeature", C.AiFeature.All },
        { "FeedbackCategory", C.FeedbackCategory.All },
        { "FeedbackStatus", C.FeedbackStatus.All },
        { "EducationLevel", C.EducationLevel.All },
        { "RequestState", C.RequestState.All },
    };

    [Theory]
    [MemberData(nameof(NhomGiaTri))]
    public void DanhSachGiaTriHopLe_KhopApp(string kotlinObject, string[] serverAll)
    {
        Assert.Equal(Kt(kotlinObject).Consts.Values.Order(), serverAll.Order());
    }

    [Fact]
    public void NotificationType_DungTaiLieu()
    {
        // App chưa có object ⇒ so với ERD notifications.type (01_erd.drawio, class_diagram_2.drawio)
        Assert.Equal(["reminder", "quiz", "reward", "streak", "system"], C.NotificationType.All);
    }

    [Fact]
    public void SettingKeys_DungTaiLieu()
    {
        Assert.Equal("config.version", C.SettingKeys.ConfigVersion);
        Assert.Equal(C.SettingKeys.ConfigVersion, Kt("ConfigKey").Consts["CONFIG_VERSION"]);
        Assert.Equal(["quota.", "game.", "xp.", "ai.", "prompt.", "abuse."], C.SettingKeys.AppPrefixes);
        Assert.Equal(["primary", "fallback", "image"], C.SettingKeys.AiSlots);

        bool HopLe(string key) => key == C.SettingKeys.ConfigVersion || C.SettingKeys.AppPrefixes.Any(key.StartsWith);

        // Khóa seed trong 02_seed_data.sql (khối INSERT INTO app_settings)
        var sql = File.ReadAllText(Path.Combine(AppContext.BaseDirectory, "Scripts", "02_seed_data.sql"));
        var block = Regex.Match(sql, @"INSERT INTO app_settings[^;]*;").Value;
        var seedKeys = Regex.Matches(block, @"^\s*\('([^']+)'", RegexOptions.Multiline).Select(m => m.Groups[1].Value).ToList();
        Assert.NotEmpty(seedKeys);
        Assert.All(seedKeys, k => Assert.True(HopLe(k), $"khóa seed '{k}' không có tiền tố app đọc"));

        // Khóa app đọc (ConfigKey) cũng phải nằm trong tiền tố server trả ở GET /config
        Assert.All(Kt("ConfigKey").Consts.Values, k => Assert.True(HopLe(k), $"khóa app '{k}' không có tiền tố server trả"));
    }

    [Fact]
    public void ConfigKeyApp_ChiCoProviderModelViTriAi()
    {
        // SA-M6 (29/11, AI qua server): /config chỉ trả ai.<vị trí>_provider/_model; app không còn đọc base_url / khóa AI
        var appKeys = Kt("ConfigKey").Consts.Values.ToHashSet();
        foreach (var slot in C.SettingKeys.AiSlots)
        {
            Assert.Contains($"ai.{slot}_provider", appKeys);
            Assert.Contains($"ai.{slot}_model", appKeys);
            Assert.DoesNotContain($"ai.{slot}_base_url", appKeys);
            Assert.DoesNotContain($"ai.{slot}_api_key", appKeys);
        }
    }
}
