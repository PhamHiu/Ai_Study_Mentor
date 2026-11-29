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
public class DashboardController(MentorDbContext db, IAuthorizationService authorization) : Controller
{
    private static readonly string[] GameFeatures = ["game", "practice"];

    [HttpGet("/admin-preview/dashboard")]
    public async Task<IActionResult> Index(string? range, string? from, string? to, CancellationToken ct)
    {
        var key = DashboardVm.Ranges.Any(r => r.Key == range) ? range! : "14";
        if (!(await authorization.AuthorizeAsync(User, AppConstants.Policies.Admin)).Succeeded)
            return View(DashboardVm.Defaults("Giao diện mẫu. Đăng nhập quản trị để xem số liệu thực từ hệ thống."));
        try
        {
            var custom = TimeBuckets.Custom(from, to);
            bool isYear = custom == null && key == "year";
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
                .Select(l => new Slim(l.UserId, l.Feature, l.Status, l.CostUsd, l.CreatedAt)).ToListAsync(ct);

            var idx = new Dictionary<DateTime, int>();
            for (int i = 0; i < keys.Count; i++) idx[keys[i]] = i;
            var chat = new int[keys.Count]; var game = new int[keys.Count];
            foreach (var l in logs)
            {
                if (!idx.TryGetValue(keyOf(l.CreatedAt.AddHours(7)), out var i)) continue;
                if (GameFeatures.Contains(l.Feature)) game[i]++; else chat[i]++;
            }
            var trend = keys.Select((k, i) => new DashPoint(label(k), chat[i], game[i])).ToList();
            var features = logs.GroupBy(l => l.Feature).Select(g => new FeatureBar(g.Key, g.Count()))
                .OrderByDescending(f => f.Calls).ToList();

            int calls = logs.Count;
            int errors = logs.Count(l => l.Status != "success");
            long questions = logs.Count(l => l.Feature == "chat");
            int activeUsers = logs.Select(l => l.UserId).Distinct().Count();
            decimal cost = logs.Sum(l => l.CostUsd);

            long totalUsers = await db.Users.LongCountAsync(ct);
            long newUsers = await db.Users.LongCountAsync(u => u.CreatedAt >= sinceUtc && u.CreatedAt < untilUtc, ct);
            int lockedUsers = await db.Users.CountAsync(u => u.Status == AppConstants.UserStatus.Locked, ct);

            int feedbackOpen = await db.Feedback.CountAsync(f => !f.IsDeleted && f.Status != AppConstants.FeedbackStatus.Done, ct);
            var since24 = DateTime.SpecifyKind(DateTime.UtcNow.AddHours(-24), DateTimeKind.Utc);
            int aiErrors24 = await db.AiUsageLogs.CountAsync(l => !l.IsDeleted && l.Status != "success" && l.CreatedAt >= since24, ct);
            int scheduled = await db.Notifications.CountAsync(n => !n.IsDeleted && n.Status == AppConstants.NotificationStatus.Scheduled, ct);

            return View(new DashboardVm(key, isYear, totalUsers, newUsers, lockedUsers, activeUsers,
                questions, calls, errors, cost, trend, features, feedbackOpen, aiErrors24, scheduled, true, null,
                custom?.FromText, custom?.ToText));
        }
        catch (Exception ex) when (ex is NpgsqlException or TimeoutException || ex is InvalidOperationException && string.IsNullOrWhiteSpace(db.Database.GetConnectionString()))
        {
            return View(DashboardVm.Defaults("Không đọc được cơ sở dữ liệu. Đang hiển thị giao diện mẫu."));
        }
    }

    private sealed record Slim(long UserId, string Feature, string Status, decimal CostUsd, DateTime CreatedAt);

    /// <summary>Mốc theo giờ Việt Nam: 7/14/30 ngày = cột theo ngày; năm = 12 cột theo tháng.</summary>
    private static (DateTime SinceUtc, List<DateTime> Keys, Func<DateTime, DateTime> KeyOf, Func<DateTime, string> Label) Plan(string key)
    {
        var now = DateTime.UtcNow.AddHours(7);
        var keys = new List<DateTime>();
        Func<DateTime, DateTime> keyOf; Func<DateTime, string> label;
        if (key == "year")
        {
            var m0 = new DateTime(now.Year, now.Month, 1);
            for (int i = 11; i >= 0; i--) keys.Add(m0.AddMonths(-i));
            keyOf = t => new DateTime(t.Year, t.Month, 1);
            label = t => t.ToString("MM/yyyy");
        }
        else
        {
            int days = key == "7" ? 7 : key == "30" ? 30 : 14;
            var d0 = now.Date;
            for (int i = days - 1; i >= 0; i--) keys.Add(d0.AddDays(-i));
            keyOf = t => t.Date; label = t => t.ToString("dd/MM");
        }
        return (DateTime.SpecifyKind(keys[0].AddHours(-7), DateTimeKind.Utc), keys, keyOf, label);
    }
}
