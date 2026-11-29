using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using Npgsql;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Models;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

// Chỉ đọc. Nhật ký kiểm toán không có thao tác sửa/xóa.
public class AuditController(MentorDbContext db, IAuthorizationService authorization) : Controller
{
    private const int PageSize = 40;

    [AllowAnonymous, HttpGet("/admin-preview/audit")]
    public async Task<IActionResult> Index(string? action, int page, CancellationToken ct)
    {
        if (!(await authorization.AuthorizeAsync(User, AppConstants.Policies.Admin)).Succeeded)
            return View(AdminAuditList.Empty("Giao diện mẫu. Đăng nhập quản trị để xem nhật ký kiểm toán."));
        try
        {
            var q = db.AuditLogs.AsNoTracking().AsQueryable();
            if (!string.IsNullOrWhiteSpace(action) && action != "all") q = q.Where(a => a.Action == action);
            int total = await q.CountAsync(ct);
            int pages = Math.Max(1, (int)Math.Ceiling(total / (double)PageSize));
            page = Math.Clamp(page < 1 ? 1 : page, 1, pages);
            var rows = await q.OrderByDescending(a => a.Id).Skip((page - 1) * PageSize).Take(PageSize)
                .Select(a => new AuditRow(a.Id, a.AdminId, a.Actor, a.Action, a.Summary, a.CreatedAt)).ToListAsync(ct);
            var actions = await db.AuditLogs.Select(a => a.Action).Distinct().OrderBy(a => a).ToListAsync(ct);
            return View(new AdminAuditList(rows, page, pages, total, action ?? "all", actions, true, null));
        }
        catch (Exception ex) when (ex is NpgsqlException or TimeoutException)
        {
            return View(AdminAuditList.Empty("Không đọc được cơ sở dữ liệu."));
        }
    }
}
