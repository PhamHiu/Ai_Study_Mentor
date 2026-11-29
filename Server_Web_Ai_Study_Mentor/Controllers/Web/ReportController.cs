using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using Npgsql;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.Models;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

[AllowAnonymous]
[ApiExplorerSettings(IgnoreApi = true)]
public class ReportController(MentorDbContext db, IAuthorizationService authorization) : Controller
{
    private static readonly string[] GameFeatures = ["game", "practice"];

    [HttpGet("/admin-preview/reports")]
    public async Task<IActionResult> Index(string? range, string? from, string? to, CancellationToken ct)
        => View(await Load(range, from, to, ct));

    [HttpGet("/admin-preview/reports/excel")]
    public async Task<IActionResult> Excel(string? range, string? from, string? to, CancellationToken ct)
    {
        var vm = await Load(range, from, to, ct);
        var bytes = ReportExcel.Build(vm);
        var tag = vm.IsCustom ? $"{vm.From}_{vm.To}" : vm.Range;
        return File(bytes, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            $"bao-cao-{tag}-{DateTime.Now:yyyyMMdd-HHmm}.xlsx");
    }

    private async Task<ReportVm> Load(string? range, string? from, string? to, CancellationToken ct)
    {
        var key = ReportVm.Ranges.Any(r => r.Key == range) ? range! : "30";
        if (!(await authorization.AuthorizeAsync(User, AppConstants.Policies.Admin)).Succeeded)
            return ReportVm.Defaults("Giao diện mẫu. Đăng nhập quản trị để xem báo cáo thật.");
        try
        {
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
                (sinceUtc, keys, keyOf, label) = Plan(key);
                untilUtc = DateTime.SpecifyKind(DateTime.UtcNow.AddDays(1), DateTimeKind.Utc);
            }

            var logs = await db.AiUsageLogs.Where(l => !l.IsDeleted && l.CreatedAt >= sinceUtc && l.CreatedAt < untilUtc)
                .Select(l => new { l.UserId, l.Feature, l.CreatedAt }).ToListAsync(ct);

            var idx = new Dictionary<DateTime, int>();
            for (int i = 0; i < keys.Count; i++) idx[keys[i]] = i;
            var chat = new int[keys.Count]; var game = new int[keys.Count];
            foreach (var l in logs)
            {
                if (!idx.TryGetValue(keyOf(l.CreatedAt.AddHours(7)), out var i)) continue;
                if (l.Feature == "chat") chat[i]++; else if (GameFeatures.Contains(l.Feature)) game[i]++;
            }
            var trend = keys.Select((k, i) => new DashPoint(label(k), chat[i], game[i])).ToList();

            long newUsers = await db.Users.LongCountAsync(u => u.CreatedAt >= sinceUtc && u.CreatedAt < untilUtc, ct);
            long questions = logs.Count(l => l.Feature == "chat");
            long games = await db.Games.LongCountAsync(g => !g.IsDeleted && g.CreatedAt >= sinceUtc && g.CreatedAt < untilUtc, ct);
            int activeUsers = logs.Select(l => l.UserId).Distinct().Count();

            var features = logs.GroupBy(l => l.Feature)
                .Select(g => new FeatureUse(g.Key, g.Select(x => x.UserId).Distinct().Count(), g.Count()))
                .OrderByDescending(f => f.Calls).ToList();

            // Môn quan tâm: tách chuỗi Subjects của người dùng
            var subjectRaw = await db.Users.Where(u => u.Subjects != null && u.Subjects != "").Select(u => u.Subjects!).ToListAsync(ct);
            var subjects = subjectRaw.SelectMany(s => s.Split(new[] { ',', ';', '|' }, StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
                .GroupBy(s => s, StringComparer.OrdinalIgnoreCase).Select(g => new SubjectBar(g.Key, g.Count()))
                .OrderByDescending(x => x.Count).Take(8).ToList();

            return new ReportVm(key, newUsers, questions, games, activeUsers, trend, subjects, features, true, null,
                custom?.FromText, custom?.ToText);
        }
        catch (Exception ex) when (ex is NpgsqlException or TimeoutException)
        {
            return ReportVm.Defaults("Không đọc được cơ sở dữ liệu.");
        }
    }

    private static DateTime WeekStart(DateTime d) => d.Date.AddDays(-(((int)d.DayOfWeek + 6) % 7));

    private static (DateTime SinceUtc, List<DateTime> Keys, Func<DateTime, DateTime> KeyOf, Func<DateTime, string> Label) Plan(string key)
    {
        var now = DateTime.UtcNow.AddHours(7);
        var keys = new List<DateTime>();
        Func<DateTime, DateTime> keyOf; Func<DateTime, string> label;
        if (key == "year")
        {
            var m0 = new DateTime(now.Year, now.Month, 1);
            for (int i = 11; i >= 0; i--) keys.Add(m0.AddMonths(-i));
            keyOf = t => new DateTime(t.Year, t.Month, 1); label = t => t.ToString("MM/yyyy");
        }
        else if (key == "90")
        {
            var w0 = WeekStart(now);
            for (int i = 12; i >= 0; i--) keys.Add(w0.AddDays(-7 * i));
            keyOf = WeekStart; label = t => t.ToString("dd/MM");
        }
        else
        {
            var d0 = now.Date;
            for (int i = 29; i >= 0; i--) keys.Add(d0.AddDays(-i));
            keyOf = t => t.Date; label = t => t.ToString("dd/MM");
        }
        return (DateTime.SpecifyKind(keys[0].AddHours(-7), DateTimeKind.Utc), keys, keyOf, label);
    }
}
