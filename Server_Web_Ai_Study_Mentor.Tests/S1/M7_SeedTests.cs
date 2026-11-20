using Npgsql;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;

namespace Server_Web_Ai_Study_Mentor.Tests.S1;

/// <summary>DB riêng cho M7: migrate ⇒ 01 ⇒ 02.</summary>
public sealed class SeedFixture : IAsyncLifetime
{
    internal PostgresDatabase Db { get; private set; } = null!;

    public async Task InitializeAsync()
    {
        Db = await PostgresDatabase.CreateAsync();
        await Db.RunScriptAsync("01_auth_user_trigger.sql");
        await Db.RunScriptAsync("02_seed_data.sql");
    }

    public async Task DisposeAsync() => await Db.DisposeAsync();
}

/// <summary>S1-M7-T1 — <c>02_seed_data.sql</c>: giá trị khớp cách app đọc (ConfigRepositoryImpl), chạy lại được, không ghi đè.</summary>
[Trait("Module", "S1-M7")]
[Trait("Task", "S1-M7-T1")]
public class M7_SeedTests(SeedFixture fx) : IClassFixture<SeedFixture>
{
    private async Task<bool> SettingIsAsync(NpgsqlConnection c, string key, string jsonType, string jsonValue) =>
        await CountAsync(c, "app_settings",
            $"setting_key = '{key}' AND jsonb_typeof(setting_value) = '{jsonType}' AND setting_value = '{jsonValue}'::jsonb") == 1;

    [Fact]
    public async Task Seed_DungDanhSachKhoa()
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        await using var cmd = new NpgsqlCommand("SELECT setting_key FROM app_settings", c);
        var keys = new List<string>();
        await using (var r = await cmd.ExecuteReaderAsync())
            while (await r.ReadAsync()) keys.Add(r.GetString(0));

        string[] expected =
        [
            "quota.chat_per_day", "quota.game_per_day", "game.max_questions", "game.exam_minutes_per_question",
            "xp.level_thresholds", "xp.stage_reward", "abuse.blocked_keywords", "config.version",
            "ai.primary_provider", "ai.primary_model", "ai.fallback_provider", "ai.fallback_model",
            "ai.image_provider", "ai.image_model"
        ];
        Assert.Equal(expected.Order(), keys.Order());
    }

    [Theory] // app đọc bằng intOrNull ⇒ phải là số JSON
    [InlineData("quota.chat_per_day", "30")]
    [InlineData("quota.game_per_day", "10")]
    [InlineData("game.max_questions", "20")]
    [InlineData("game.exam_minutes_per_question", "1")]
    [InlineData("config.version", "1")]
    public async Task Seed_SettingSo(string key, string value)
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        Assert.True(await SettingIsAsync(c, key, "number", value), $"{key} phải là số {value}");
    }

    [Theory] // app đọc bằng JsonArray
    [InlineData("xp.level_thresholds", "[100,250,500,1000]")]
    [InlineData("xp.stage_reward", "[20,40,60,50]")]
    [InlineData("abuse.blocked_keywords", "[]")]
    public async Task Seed_SettingMang(string key, string value)
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        Assert.True(await SettingIsAsync(c, key, "array", value), $"{key} phải là mảng {value}");
    }

    [Theory] // 3 vị trí AI × (provider, model) — chuỗi JSON
    [InlineData("ai.primary_provider", "deepseek")]
    [InlineData("ai.primary_model", "deepseek-v4.1-flash")]
    [InlineData("ai.fallback_provider", "vilao")]
    [InlineData("ai.fallback_model", "vgpt/gpt-6.1-sol")]
    [InlineData("ai.image_provider", "vilao")]
    [InlineData("ai.image_model", "bh5/gemini-3.1-flash-lite-image")]
    public async Task Seed_6KhoaAi_LaChuoi(string key, string value)
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        Assert.True(await SettingIsAsync(c, key, "string", $"\"{value}\""), $"{key} phải là chuỗi {value}");
    }

    [Fact]
    public async Task Seed_KhongCoBaseUrl_ApiKey_Prompt_TrongAppSettings()
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        Assert.Equal(0L, await CountAsync(c, "app_settings",
            "setting_key LIKE 'ai.%\\_base\\_url' OR setting_key LIKE 'ai.%\\_api\\_key' OR setting_key LIKE 'prompt.%'"));
    }

    [Theory] // mỗi cặp (provider, model) của 3 vị trí có 1 dòng ai_models; không có khóa thật trong script
    [InlineData("deepseek", "deepseek-v4.1-flash")]
    [InlineData("vilao", "vgpt/gpt-6.1-sol")]
    [InlineData("vilao", "bh5/gemini-3.1-flash-lite-image")]
    public async Task Seed_AiModels_KhopVoiKhoaAi(string provider, string model)
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        Assert.Equal(1L, await CountAsync(c, "ai_models",
            $"provider = '{provider}' AND model = '{model}' AND base_url = 'https://api.vilao.ai/v1' " +
            "AND api_key = '' AND input_price_per_1m = 0 AND output_price_per_1m = 0"));
    }

    [Fact]
    public async Task Seed_AiModels_Dung3Dong()
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        Assert.Equal(3L, await CountAsync(c, "ai_models"));
    }

    [Theory] // = App_Ai_Study_Mentor/.../data/local/seed/DefaultRewardCatalog.kt
    [InlineData(1, 2, "Avatar Cú mèo", "Ảnh đại diện cú mèo chăm học", "avatar", "avatar_owl")]
    [InlineData(2, 3, "Theme Đại dương", "Giao diện màu xanh biển", "theme", "theme_ocean")]
    [InlineData(3, 4, "Huy hiệu Chăm chỉ", "Đạt cấp 4 trong hành trình học tập", "badge", "badge_diligent")]
    [InlineData(4, 5, "Avatar Phi hành gia", null, "avatar", "avatar_astronaut")]
    [InlineData(5, 6, "Theme Thiên hà", null, "theme", "theme_galaxy")]
    public async Task Seed_LevelRewards_KhopApp(long id, int level, string name, string? description, string type, string value)
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        await using var cmd = new NpgsqlCommand(
            "SELECT count(*) FROM level_rewards WHERE reward_id = @id AND level_required = @level AND reward_name = @name " +
            "AND description IS NOT DISTINCT FROM @desc AND reward_type = @type AND reward_value = @value AND quantity_remaining IS NULL", c);
        cmd.Parameters.AddWithValue("id", id);
        cmd.Parameters.AddWithValue("level", level);
        cmd.Parameters.AddWithValue("name", name);
        cmd.Parameters.Add(new NpgsqlParameter("desc", NpgsqlTypes.NpgsqlDbType.Text) { Value = (object?)description ?? DBNull.Value });
        cmd.Parameters.AddWithValue("type", type);
        cmd.Parameters.AddWithValue("value", value);
        Assert.Equal(1L, (long)(await cmd.ExecuteScalarAsync())!);
    }

    [Fact]
    public Task Seed_ThemRewardMoi_KhongTrungKhoa() => fx.Db.ExecInRollbackAsync(async c =>
        Assert.Equal(6L, await LevelRewardAsync(c))); // setval sau khi seed id 1–5

    [Fact]
    public Task Seed_ChayLan2_KhongLoi_KhongDoiSoDong() => fx.Db.ExecInRollbackAsync(async c =>
    {
        var settings = await CountAsync(c, "app_settings");
        var rewards = await CountAsync(c, "level_rewards");
        var models = await CountAsync(c, "ai_models");

        await ExecAsync(c, PostgresDatabase.ReadScript("02_seed_data.sql"));

        Assert.Equal(settings, await CountAsync(c, "app_settings"));
        Assert.Equal(rewards, await CountAsync(c, "level_rewards"));
        Assert.Equal(models, await CountAsync(c, "ai_models"));
    });

    [Fact]
    public Task Seed_ChayLan2_KhongGhiDeGiaTriAdminDaSua() => fx.Db.ExecInRollbackAsync(async c =>
    {
        await ExecAsync(c, "UPDATE app_settings SET setting_value = '50' WHERE setting_key = 'quota.chat_per_day'");
        await ExecAsync(c, "UPDATE ai_models SET api_key = 'sk-admin' WHERE model = 'deepseek-v4.1-flash'");
        await ExecAsync(c, "UPDATE level_rewards SET reward_name = 'Đổi tên' WHERE reward_id = 1");

        await ExecAsync(c, PostgresDatabase.ReadScript("02_seed_data.sql"));

        Assert.True(await SettingIsAsync(c, "quota.chat_per_day", "number", "50"));
        Assert.Equal(1L, await CountAsync(c, "ai_models", "model = 'deepseek-v4.1-flash' AND api_key = 'sk-admin'"));
        Assert.Equal(1L, await CountAsync(c, "level_rewards", "reward_id = 1 AND reward_name = 'Đổi tên'"));
    });
}
