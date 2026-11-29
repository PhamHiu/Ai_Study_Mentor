using System.Reflection;
using Microsoft.AspNetCore.DataProtection;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.Controllers.Web;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Models;
using Server_Web_Ai_Study_Mentor.Repositories;
using Server_Web_Ai_Study_Mentor.Services;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.AI;

/// <summary>SA-M7 — Web Admin <c>/AiConfig</c>: quản lý <c>ai_models</c> (khóa mã hóa, chỉ ghi) + chọn model cho 3 vị trí.</summary>
[Trait("Module", "SA-M7")]
public class M7_AiConfigServiceTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private readonly AiKeyProtector _keys = new(new EphemeralDataProtectionProvider());

    private async Task<T> RunAsync<T>(Func<AiConfigService, Task<T>> action)
    {
        await using var ctx = ModelFactory.CreateContext(fx.Db.ConnectionString);
        return await action(new AiConfigService(new SettingRepository(ctx), new UnitOfWork(ctx), _keys, TimeProvider.System));
    }

    private Task RunAsync(Func<AiConfigService, Task> action) => RunAsync(async s => { await action(s); return true; });

    private async Task<(string ApiKey, string BaseUrl, decimal In, decimal Out)> RowAsync(string provider, string model)
    {
        await using var ctx = ModelFactory.CreateContext(fx.Db.ConnectionString);
        var m = await ctx.AiModels.AsNoTracking().SingleAsync(x => x.Provider == provider && x.Model == model);
        return (m.ApiKey, m.BaseUrl, m.InputPricePer1M, m.OutputPricePer1M);
    }

    private async Task<string?> SettingAsync(string key)
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        return (string?)await ScalarAsync(c, $"SELECT setting_value::text FROM app_settings WHERE setting_key = '{key}'");
    }

    private async Task<long> AdminAsync()
    {
        await using var c = await fx.Db.OpenConnectionAsync();
        return await UserAsync(c);   // app_settings.updated_by có khóa ngoại ⇒ cần user thật
    }

    private static AiModelFormViewModel Form(string provider, string model = "m-1", string? apiKey = "sk-moi-9876", long? id = null) => new()
    {
        ModelId = id, Provider = provider, Model = model, BaseUrl = "https://api.test/v1", ApiKey = apiKey,
        InputPricePer1M = 0.25m, OutputPricePer1M = 1.5m,
    };

    private static async Task AssertInvalidAsync(Func<Task> act)
    {
        var e = await Assert.ThrowsAsync<AppException>(act);
        Assert.Equal(400, e.StatusCode);
    }

    // ── T1 xem ──

    [Fact]
    [Trait("Task", "SA-M7-T1")]
    public async Task Get_DanhSachSeed_KhoaDaChe_ViTriDangChon()
    {
        await using (var c = await fx.Db.OpenConnectionAsync())
            await ExecAsync(c, $"UPDATE ai_models SET api_key = '{_keys.Protect("sk-primary-1234")}' WHERE model = 'deepseek-v4.1-flash'");

        var vm = await RunAsync(s => s.GetAsync(CancellationToken.None));

        var primary = vm.Models.Single(m => m.Model == "deepseek-v4.1-flash");
        Assert.Equal(("deepseek", "https://api.vilao.ai/v1", "••••1234"), (primary.Provider, primary.BaseUrl, primary.MaskedKey));
        Assert.Equal("(chưa có)", vm.Models.Single(m => m.Model == "vgpt/gpt-6.1-sol").MaskedKey);
        Assert.Equal(primary.ModelId, vm.Slots["primary"]);
        Assert.Equal(vm.Models.Single(m => m.Model == "bh5/gemini-3.1-flash-lite-image").ModelId, vm.Slots["image"]);
        Assert.DoesNotContain(vm.Models, m => m.MaskedKey.Contains("sk-"));
    }

    // ── T2 thêm / sửa ──

    [Fact]
    [Trait("Task", "SA-M7-T2")]
    public async Task Them_LuuKhoaMaHoa()
    {
        var id = await RunAsync(s => s.SaveModelAsync(Form("p-them"), CancellationToken.None));

        var row = await RowAsync("p-them", "m-1");
        Assert.True(id > 0);
        Assert.StartsWith(AiKeyProtector.Prefix, row.ApiKey);
        Assert.Equal("sk-moi-9876", _keys.Unprotect(row.ApiKey));
        Assert.Equal(("https://api.test/v1", 0.25m, 1.5m), (row.BaseUrl, row.In, row.Out));
    }

    [Fact]
    [Trait("Task", "SA-M7-T2")]
    public async Task Sua_KhoaTrong_GiuKhoaCu_KhoaMoi_ThayKhoa()
    {
        var id = await RunAsync(s => s.SaveModelAsync(Form("p-sua"), CancellationToken.None));
        var oldKey = (await RowAsync("p-sua", "m-1")).ApiKey;

        await RunAsync(s => s.SaveModelAsync(Form("p-sua", apiKey: "  ", id: id) with { BaseUrl = "https://khac.test/v1" }, CancellationToken.None));
        Assert.Equal((oldKey, "https://khac.test/v1"), ((await RowAsync("p-sua", "m-1")).ApiKey, (await RowAsync("p-sua", "m-1")).BaseUrl));

        await RunAsync(s => s.SaveModelAsync(Form("p-sua", apiKey: "sk-thay-0000", id: id), CancellationToken.None));
        Assert.Equal("sk-thay-0000", _keys.Unprotect((await RowAsync("p-sua", "m-1")).ApiKey));
    }

    [Fact]
    [Trait("Task", "SA-M7-T2")]
    public async Task GetForm_KhongTraKhoa_ChiTraBanChe()
    {
        var id = await RunAsync(s => s.SaveModelAsync(Form("p-form"), CancellationToken.None));

        var form = await RunAsync(s => s.GetFormAsync(id, CancellationToken.None));

        Assert.Null(form!.ApiKey);
        Assert.Equal("••••9876", form.MaskedKey);
        Assert.Null(await RunAsync(s => s.GetFormAsync(999_999, CancellationToken.None)));
    }

    public static TheoryData<string> FormSai => new() { "provider dài", "model rỗng", "url sai", "url ftp", "giá âm" };

    [Theory]
    [Trait("Task", "SA-M7-T2")]
    [MemberData(nameof(FormSai))]
    public async Task FormSai_400(string kind)
    {
        var f = Form("p-sai");
        f = kind switch
        {
            "provider dài" => f with { Provider = new string('p', 21) },
            "model rỗng" => f with { Model = " " },
            "url sai" => f with { BaseUrl = "khong-phai-url" },
            "url ftp" => f with { BaseUrl = "ftp://x/v1" },
            _ => f with { InputPricePer1M = -1 },
        };

        await AssertInvalidAsync(() => RunAsync(s => s.SaveModelAsync(f, CancellationToken.None)));
    }

    [Fact]
    [Trait("Task", "SA-M7-T2")]
    public async Task TrungProviderModel_400()
    {
        await RunAsync(s => s.SaveModelAsync(Form("p-trung"), CancellationToken.None));

        await AssertInvalidAsync(() => RunAsync(s => s.SaveModelAsync(Form("p-trung"), CancellationToken.None)));
    }

    // ── T3 chọn vị trí ──

    [Fact]
    [Trait("Task", "SA-M7-T3")]
    public async Task ChonViTri_GhiProviderModel_VersionTang()
    {
        var id = await RunAsync(s => s.SaveModelAsync(Form("p-slot", "m-slot"), CancellationToken.None));
        var before = long.Parse((await SettingAsync(C.SettingKeys.ConfigVersion))!);
        var vm = await RunAsync(s => s.GetAsync(CancellationToken.None));
        var admin = await AdminAsync();

        await RunAsync(s => s.SetSlotsAsync(admin, new AiSlotsFormViewModel { Primary = vm.Slots["primary"], Fallback = id, Image = vm.Slots["image"] }, CancellationToken.None));

        Assert.Equal("\"p-slot\"", await SettingAsync("ai.fallback_provider"));
        Assert.Equal("\"m-slot\"", await SettingAsync("ai.fallback_model"));
        Assert.Equal("\"deepseek\"", await SettingAsync("ai.primary_provider"));
        await using (var c = await fx.Db.OpenConnectionAsync())
            Assert.Equal(admin, await LongAsync(c, "SELECT updated_by FROM app_settings WHERE setting_key = 'ai.fallback_model'"));
        Assert.True(long.Parse((await SettingAsync(C.SettingKeys.ConfigVersion))!) > before);

        // trả lại như seed cho các test khác
        var seedFallback = (await RunAsync(s => s.GetAsync(CancellationToken.None))).Models.Single(m => m.Model == "vgpt/gpt-6.1-sol").ModelId;
        await RunAsync(s => s.SetSlotsAsync(admin, new AiSlotsFormViewModel { Primary = vm.Slots["primary"], Fallback = seedFallback, Image = vm.Slots["image"] }, CancellationToken.None));
    }

    [Fact]
    [Trait("Task", "SA-M7-T3")]
    public async Task ChonViTri_ModelKhongTonTai_400()
    {
        var admin = await AdminAsync();
        await AssertInvalidAsync(() => RunAsync(s =>
            s.SetSlotsAsync(admin, new AiSlotsFormViewModel { Primary = 999_999, Fallback = null, Image = null }, CancellationToken.None)));
    }

    // ── T4 controller ──

    [Fact]
    [Trait("Task", "SA-M7-T4")]
    public void Controller_LaTrangAdmin()
    {
        var t = typeof(AiConfigController);
        Assert.True(t.IsSubclassOf(typeof(AdminBaseController)));   // policy Admin + chống CSRF
        Assert.Null(t.GetCustomAttribute<Microsoft.AspNetCore.Authorization.AllowAnonymousAttribute>());
        foreach (var post in new[] { "Create", "Edit", "Slots" })
            Assert.Contains(t.GetMethods(), m => m.Name == post && m.GetCustomAttribute<HttpPostAttribute>() != null);
    }

    [Fact]
    [Trait("Task", "SA-M7-T4")]
    public void Sidebar_CoLinkAiConfig()
    {
        var sidebar = File.ReadAllText(Path.Combine(RepoPaths.ServerSourceRoot, "Views", "Shared", "Partials", "_Sidebar.cshtml"));
        Assert.Contains("href=\"/AiConfig\"", sidebar);
    }
}
