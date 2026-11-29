using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using Npgsql;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.Models;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

public class UserController(MentorDbContext db, IAuthorizationService authorization) : AdminBaseController
{
    private const int PageSize = 20;

    private async Task<bool> IsAdmin() =>
        (await authorization.AuthorizeAsync(User, AppConstants.Policies.Admin)).Succeeded;

    private static DateTime TodayStartUtc() =>
        DateTime.SpecifyKind(DateTime.UtcNow.AddHours(7).Date.AddHours(-7), DateTimeKind.Utc);

    [AllowAnonymous, HttpGet("/admin-preview/users")]
    public async Task<IActionResult> Index(string? q, string? status, int page, CancellationToken ct)
    {
        if (!await IsAdmin())
            return View(AdminUserList.Empty("Giao diện mẫu. Đăng nhập quản trị để xem danh sách người dùng thật."));
        try
        {
            status = status is "active" or "locked" ? status : "all";
            var query = db.Users.AsNoTracking().AsQueryable();
            if (!string.IsNullOrWhiteSpace(q))
            {
                var term = q.Trim();
                if (long.TryParse(term, out var uid)) query = query.Where(u => u.UserId == uid);
                else query = query.Where(u => (u.DisplayName != null && EF.Functions.ILike(u.DisplayName, $"%{term}%"))
                    || (u.Email != null && EF.Functions.ILike(u.Email, $"%{term}%")));
            }
            if (status != "all") query = query.Where(u => u.Status == status);

            int total = await query.CountAsync(ct);
            int pages = Math.Max(1, (int)Math.Ceiling(total / (double)PageSize));
            page = Math.Clamp(page < 1 ? 1 : page, 1, pages);

            var users = await query.OrderByDescending(u => u.UpdatedAt)
                .Skip((page - 1) * PageSize).Take(PageSize)
                .Select(u => new { u.UserId, u.DisplayName, u.Email, u.EducationLevel, u.Level, u.TotalXp, u.Status, u.UpdatedAt })
                .ToListAsync(ct);

            var ids = users.Select(u => u.UserId).ToList();
            var since = TodayStartUtc();
            var asked = await db.AiUsageLogs.Where(l => !l.IsDeleted && l.Feature == "chat" && l.CreatedAt >= since && ids.Contains(l.UserId))
                .GroupBy(l => l.UserId).Select(g => new { g.Key, C = g.Count() }).ToDictionaryAsync(x => x.Key, x => x.C, ct);

            var rows = users.Select(u => new AdminUserRow(u.UserId, u.DisplayName ?? "Chưa đặt tên", u.Email,
                u.EducationLevel, u.Level, u.TotalXp, asked.GetValueOrDefault(u.UserId), u.UpdatedAt, u.Status)).ToList();

            return View(new AdminUserList(rows, page, pages, total, q, status, true, null));
        }
        catch (Exception ex) when (ex is NpgsqlException or TimeoutException)
        {
            return View(AdminUserList.Empty("Không đọc được cơ sở dữ liệu."));
        }
    }

    [AllowAnonymous, HttpGet("/admin-preview/users/details")]
    public async Task<IActionResult> Details(long id, CancellationToken ct)
    {
        if (!await IsAdmin())
            return View(AdminUserDetail.Empty("Giao diện mẫu. Đăng nhập quản trị để xem chi tiết người dùng."));
        try
        {
            var u = await db.Users.AsNoTracking().FirstOrDefaultAsync(x => x.UserId == id, ct);
            if (u is null) return View(AdminUserDetail.Empty("Không tìm thấy người dùng."));

            var since = TodayStartUtc();
            var monthStart = DateTime.SpecifyKind(new DateTime(DateTime.UtcNow.AddHours(7).Year, DateTime.UtcNow.AddHours(7).Month, 1).AddHours(-7), DateTimeKind.Utc);

            int conversations = await db.Conversations.CountAsync(c => !c.IsDeleted && c.UserId == id, ct);
            int questions = await db.AiUsageLogs.CountAsync(l => !l.IsDeleted && l.Feature == "chat" && l.UserId == id, ct);
            int games = await db.Games.CountAsync(g => !g.IsDeleted && g.UserId == id, ct);
            int askedToday = await db.AiUsageLogs.CountAsync(l => !l.IsDeleted && l.Feature == "chat" && l.UserId == id && l.CreatedAt >= since, ct);
            decimal costMonth = await db.AiUsageLogs.Where(l => !l.IsDeleted && l.UserId == id && l.CreatedAt >= monthStart).SumAsync(l => (decimal?)l.CostUsd, ct) ?? 0m;

            return View(new AdminUserDetail(u.UserId, u.DisplayName ?? "Chưa đặt tên", u.Email, u.AuthUserId.ToString(),
                u.EducationLevel, u.Level, u.TotalXp, u.Subjects, u.ExplanationStyle, u.Status, u.CreatedAt, u.UpdatedAt,
                !string.IsNullOrEmpty(u.FcmToken), conversations, questions, games, askedToday, 30, costMonth, true, null));
        }
        catch (Exception ex) when (ex is NpgsqlException or TimeoutException)
        {
            return View(AdminUserDetail.Empty("Không đọc được cơ sở dữ liệu."));
        }
    }

    [HttpPost("/admin/users/status")]
    public async Task<IActionResult> SetStatus(long id, string status, CancellationToken ct)
    {
        var target = status == "locked" ? AppConstants.UserStatus.Locked : AppConstants.UserStatus.Active;
        if (id == CurrentAdminId && target == AppConstants.UserStatus.Locked)
        {
            Flash("Không thể tự khóa tài khoản của chính mình.", true);
            return RedirectToAction(nameof(Details), new { id });
        }
        try
        {
            var count = await db.Users.Where(u => u.UserId == id).ExecuteUpdateAsync(s => s
                .SetProperty(u => u.Status, target).SetProperty(u => u.UpdatedAt, DateTime.UtcNow), ct);
            if (count == 1)
            {
                Audit(db, target == AppConstants.UserStatus.Locked ? "user.lock" : "user.unlock",
                    $"{(target == AppConstants.UserStatus.Locked ? "Khóa" : "Mở khóa")} tài khoản #{id}");
                await db.SaveChangesAsync(ct);
            }
            Flash(count == 1 ? (target == AppConstants.UserStatus.Locked ? "Đã khóa tài khoản." : "Đã mở khóa tài khoản.") : "Không tìm thấy người dùng.", count != 1);
        }
        catch (Exception ex) when (ex is DbUpdateException or NpgsqlException or TimeoutException)
        { Flash("Không thể cập nhật trạng thái tài khoản.", true); }
        return RedirectToAction(nameof(Details), new { id });
    }
}
