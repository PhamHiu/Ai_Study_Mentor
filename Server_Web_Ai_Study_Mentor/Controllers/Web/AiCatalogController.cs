using Microsoft.AspNetCore.Mvc;
using Microsoft.AspNetCore.Authorization;
using Microsoft.EntityFrameworkCore;
using Npgsql;
using System.Text.Json;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Models;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

public class AiCatalogController(MentorDbContext db, IAuthorizationService authorization) : AdminBaseController
{
    private static string NormPeriod(string? p) =>
        AdminAiCatalog.Periods.Any(x => x.Key == p) ? p! : "day";

    [AllowAnonymous, HttpGet("/admin-preview/settings")]
    public async Task<IActionResult> Settings(string? period, string? from, string? to, CancellationToken ct) =>
        View("~/Views/Setting/Index.cshtml", await Load(NormPeriod(period), from, to, ct));

    [AllowAnonymous, HttpGet("/admin-preview/ai")]
    public async Task<IActionResult> Usage(string? period, string? from, string? to, CancellationToken ct) =>
        View("~/Views/AiUsage/Index.cshtml", await Load(NormPeriod(period), from, to, ct));

    private async Task<AdminAiCatalog> Load(string period, string? from, string? to, CancellationToken ct)
    {
        if (!(await authorization.AuthorizeAsync(User, AppConstants.Policies.Admin)).Succeeded)
            return AdminAiCatalog.Defaults("Cấu hình mặc định trong mã nguồn. Đăng nhập quản trị để xem cấu hình, chi phí và lượt gọi thực tế.");
        try
        {
            var models = await db.AiModels.OrderBy(m => m.Provider).ThenBy(m => m.Model).ToListAsync(ct);
            var settings = await db.AppSettings.Where(s => s.SettingKey.StartsWith("ai.") &&
                    (s.SettingKey.EndsWith("_provider") || s.SettingKey.EndsWith("_model")))
                .ToDictionaryAsync(s => s.SettingKey, s => JsonSerializer.Deserialize<string>(s.SettingValue, (JsonSerializerOptions?)null) ?? "", ct);

            var custom = TimeBuckets.Custom(from, to);
            DateTime sinceUtc, untilUtc;
            List<DateTime> keys; Func<DateTime, DateTime> keyOf; Func<DateTime, string> label;
            if (custom != null)
            {
                sinceUtc = custom.SinceUtc; untilUtc = custom.UntilUtc;
                keys = custom.Keys; keyOf = custom.KeyOf; label = custom.Label;
            }
            else
            {
                (sinceUtc, keys, keyOf, label) = PlanPeriod(period);
                untilUtc = DateTime.SpecifyKind(DateTime.UtcNow.AddDays(1), DateTimeKind.Utc);
            }
            var logs = await db.AiUsageLogs.Where(l => !l.IsDeleted && l.CreatedAt >= sinceUtc && l.CreatedAt < untilUtc)
                .Select(l => new UsageSlim(l.Provider, l.Model, l.KeyRef, l.Feature, l.Status, l.InputTokens, l.OutputTokens, l.CostUsd, l.CreatedAt))
                .ToListAsync(ct);

            // Biểu đồ theo kỳ
            var idx = new Dictionary<DateTime, int>();
            for (int i = 0; i < keys.Count; i++) idx[keys[i]] = i;
            var calls = new int[keys.Count]; var ok = new int[keys.Count]; var err = new int[keys.Count];
            var toks = new long[keys.Count]; var cost = new decimal[keys.Count];
            foreach (var l in logs)
            {
                if (!idx.TryGetValue(keyOf(l.CreatedAt.AddHours(7)), out var i)) continue;
                calls[i]++; if (l.Status == "success") ok[i]++; else err[i]++;
                toks[i] += l.InputTokens + l.OutputTokens; cost[i] += l.CostUsd;
            }
            var series = keys.Select((k, i) => new TimeBucket(label(k), calls[i], ok[i], err[i], toks[i], cost[i])).ToList();

            // Số liệu theo model
            var mstat = logs.GroupBy(l => (l.Provider, l.Model)).ToDictionary(g => g.Key, g => (
                calls: g.Count(), ok: g.Count(x => x.Status == "success"),
                intok: g.Sum(x => (long)x.InputTokens), outtok: g.Sum(x => (long)x.OutputTokens), cost: g.Sum(x => x.CostUsd)));

            // Bảng chi tiết theo khóa / chức năng
            var activity = logs.GroupBy(l => new { l.Provider, l.Model, l.KeyRef, l.Feature, l.Status })
                .Select(g => new ApiActivity(g.Key.Provider, g.Key.Model, g.Key.KeyRef, g.Key.Feature, g.Key.Status,
                    g.Count(), g.Sum(x => (long)x.InputTokens), g.Sum(x => (long)x.OutputTokens), g.Sum(x => x.CostUsd))).ToList();

            var rows = models.Select(m =>
            {
                var s = mstat.TryGetValue((m.Provider, m.Model), out var v) ? v : default;
                bool hasKey = !string.IsNullOrEmpty(m.ApiKey);
                string tail = hasKey && m.ApiKey.Length >= 4 ? m.ApiKey[^4..] : "";
                return new AdminModelRow(m.ModelId, m.Provider, m.Model, m.BaseUrl, m.InputPricePer1M, m.OutputPricePer1M, m.PricePerRequest,
                    hasKey, tail, s.calls, s.ok, s.intok, s.outtok, s.cost);
            }).ToList();

            return new(rows, settings, activity, series, period, true, null, custom?.FromText, custom?.ToText);
        }
        catch (Exception ex) when (ex is NpgsqlException or TimeoutException || ex is InvalidOperationException && string.IsNullOrWhiteSpace(db.Database.GetConnectionString()))
        {
            return AdminAiCatalog.Defaults("Không đọc được cơ sở dữ liệu. Đang hiển thị cấu hình mặc định, chưa có số liệu sử dụng.");
        }
    }

    private sealed record UsageSlim(string Provider, string Model, string? KeyRef, string Feature, string Status, int InputTokens, int OutputTokens, decimal CostUsd, DateTime CreatedAt);

    private static DateTime WeekStart(DateTime d) => d.Date.AddDays(-(((int)d.DayOfWeek + 6) % 7));

    /// <summary>Mốc thời gian theo kỳ, tính theo giờ Việt Nam (UTC+7).</summary>
    private static (DateTime SinceUtc, List<DateTime> Keys, Func<DateTime, DateTime> KeyOf, Func<DateTime, string> Label) PlanPeriod(string period)
    {
        var now = DateTime.UtcNow.AddHours(7);
        var keys = new List<DateTime>();
        Func<DateTime, DateTime> keyOf; Func<DateTime, string> label;
        switch (period)
        {
            case "hour":
                var h0 = new DateTime(now.Year, now.Month, now.Day, now.Hour, 0, 0);
                for (int i = 23; i >= 0; i--) keys.Add(h0.AddHours(-i));
                keyOf = t => new DateTime(t.Year, t.Month, t.Day, t.Hour, 0, 0);
                label = t => t.ToString("HH") + "h"; break;
            case "week":
                var w0 = WeekStart(now);
                for (int i = 11; i >= 0; i--) keys.Add(w0.AddDays(-7 * i));
                keyOf = WeekStart; label = t => t.ToString("dd/MM"); break;
            case "month":
                var m0 = new DateTime(now.Year, now.Month, 1);
                for (int i = 11; i >= 0; i--) keys.Add(m0.AddMonths(-i));
                keyOf = t => new DateTime(t.Year, t.Month, 1);
                label = t => t.ToString("MM/yyyy"); break;
            case "year":
                var y0 = new DateTime(now.Year, 1, 1);
                for (int i = 4; i >= 0; i--) keys.Add(y0.AddYears(-i));
                keyOf = t => new DateTime(t.Year, 1, 1);
                label = t => t.ToString("yyyy"); break;
            default:
                var d0 = now.Date;
                for (int i = 13; i >= 0; i--) keys.Add(d0.AddDays(-i));
                keyOf = t => t.Date; label = t => t.ToString("dd/MM"); break;
        }
        return (DateTime.SpecifyKind(keys[0].AddHours(-7), DateTimeKind.Utc), keys, keyOf, label);
    }

    [HttpPost("/admin/ai/models")]
    public async Task<IActionResult> Add(string provider, string model, string baseUrl, string? apiKey, decimal? input, decimal? output, decimal? perReq, CancellationToken ct)
    {
        provider = provider?.Trim() ?? ""; model = model?.Trim() ?? "";
        if (!Valid(provider, model, baseUrl, input, output) || !ValidPrices(perReq ?? 0))
        {
            Flash("Kiểm tra nhà cung cấp, mã model, URL HTTPS, đơn giá token và giá mỗi ảnh.", true);
            return RedirectToAction(nameof(Settings));
        }
        db.AiModels.Add(new AiModel
        {
            Provider = provider, Model = model, BaseUrl = baseUrl.TrimEnd('/'), ApiKey = apiKey?.Trim() ?? "",
            InputPricePer1M = input!.Value, OutputPricePer1M = output!.Value, PricePerRequest = perReq ?? 0
        });
        Audit(db, "model.add", $"Thêm model {provider}/{model} (vào {input}/1M, ra {output}/1M, ảnh {perReq ?? 0})");
        try { await db.SaveChangesAsync(ct); Flash("Đã thêm model vào danh mục."); }
        catch (DbUpdateException ex) when (ex.InnerException is PostgresException { SqlState: PostgresErrorCodes.UniqueViolation })
        { Flash("Cặp nhà cung cấp và model đã tồn tại.", true); }
        catch (Exception ex) when (ex is DbUpdateException or NpgsqlException or TimeoutException)
        { Flash("Không thể lưu model vào cơ sở dữ liệu.", true); }
        return RedirectToAction(nameof(Settings));
    }

    [HttpPost("/admin/ai/models/edit")]
    public async Task<IActionResult> Edit(long id, string provider, string model, string baseUrl, string? apiKey, decimal? input, decimal? output, decimal? perReq, CancellationToken ct)
    {
        provider = provider?.Trim() ?? ""; model = model?.Trim() ?? "";
        if (!Valid(provider, model, baseUrl, input, output) || !ValidPrices(perReq ?? 0))
        {
            Flash("Kiểm tra nhà cung cấp, mã model, URL HTTPS, đơn giá token và giá mỗi ảnh.", true);
            return RedirectToAction(nameof(Settings));
        }
        try
        {
            var m = await db.AiModels.FirstOrDefaultAsync(x => x.ModelId == id, ct);
            if (m is null) { Flash("Không tìm thấy model.", true); return RedirectToAction(nameof(Settings)); }
            m.Provider = provider; m.Model = model; m.BaseUrl = baseUrl.TrimEnd('/');
            m.InputPricePer1M = input!.Value; m.OutputPricePer1M = output!.Value; m.PricePerRequest = perReq ?? 0;
            var key = apiKey?.Trim();
            bool keyChanged = !string.IsNullOrEmpty(key);
            if (keyChanged) m.ApiKey = key!; // để trống = giữ khóa cũ
            Audit(db, "model.edit", $"Sửa model #{id} {provider}/{model} (vào {input}/1M, ra {output}/1M, ảnh {perReq ?? 0}{(keyChanged ? ", đổi khóa API" : "")})");
            await db.SaveChangesAsync(ct);
            Flash("Đã lưu thay đổi cho model.");
        }
        catch (DbUpdateException ex) when (ex.InnerException is PostgresException { SqlState: PostgresErrorCodes.UniqueViolation })
        { Flash("Cặp nhà cung cấp và model đã tồn tại.", true); }
        catch (Exception ex) when (ex is DbUpdateException or NpgsqlException or TimeoutException)
        { Flash("Không thể lưu model vào cơ sở dữ liệu.", true); }
        return RedirectToAction(nameof(Settings));
    }

    [HttpPost("/admin/ai/models/delete")]
    public async Task<IActionResult> Delete(long id, CancellationToken ct)
    {
        try
        {
            var m = await db.AiModels.FirstOrDefaultAsync(x => x.ModelId == id, ct);
            if (m is null) { Flash("Không tìm thấy model.", true); return RedirectToAction(nameof(Settings)); }
            db.AiModels.Remove(m);
            Audit(db, "model.delete", $"Xóa model #{id} {m.Provider}/{m.Model}");
            await db.SaveChangesAsync(ct);
            Flash("Đã xóa model khỏi danh mục.");
        }
        catch (Exception ex) when (ex is DbUpdateException or NpgsqlException or TimeoutException)
        { Flash("Không thể xóa model khỏi cơ sở dữ liệu.", true); }
        return RedirectToAction(nameof(Settings));
    }

    [HttpPost("/admin/ai/prices")]
    public async Task<IActionResult> Price(long id, decimal? input, decimal? output, decimal? perReq, CancellationToken ct)
    {
        if (!ModelState.IsValid || !ValidPrices(input, output, perReq ?? 0)) Flash("Đơn giá phải từ 0 đến 999999.9999 USD, tối đa 4 chữ số thập phân.", true);
        else
        {
            try
            {
                var count = await db.AiModels.Where(m => m.ModelId == id).ExecuteUpdateAsync(u => u
                    .SetProperty(m => m.InputPricePer1M, input!.Value).SetProperty(m => m.OutputPricePer1M, output!.Value)
                    .SetProperty(m => m.PricePerRequest, perReq ?? 0), ct);
                if (count == 1) { Audit(db, "model.price", $"Đổi giá model #{id} (vào {input}/1M, ra {output}/1M, ảnh {perReq ?? 0})"); await db.SaveChangesAsync(ct); }
                Flash(count == 1 ? "Đã lưu đơn giá cho lượt đồng bộ mới." : "Không tìm thấy model.", count != 1);
            }
            catch (Exception ex) when (ex is NpgsqlException or TimeoutException)
            { Flash("Không thể lưu giá vào cơ sở dữ liệu.", true); }
        }
        return RedirectToAction(nameof(Usage));
    }

    private bool Valid(string provider, string model, string baseUrl, decimal? input, decimal? output) =>
        ModelState.IsValid && provider.Length is > 0 and <= 20 && model.Length is > 0 and <= 60 &&
        Uri.TryCreate(baseUrl, UriKind.Absolute, out var uri) && uri.Scheme == "https" &&
        uri.UserInfo.Length + uri.Fragment.Length + uri.Query.Length == 0 && baseUrl.Length <= 500 && ValidPrices(input, output);

    private static bool ValidPrices(params decimal?[] prices) =>
        prices.All(p => p is >= 0 and <= 999999.9999m && decimal.Round(p.Value, 4) == p);
}
