using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using Npgsql;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.Models;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

public class FeedbackController(MentorDbContext db, IAuthorizationService authorization) : AdminBaseController
{
    private const int PageSize = 20;
    private static readonly string[] Statuses = [AppConstants.FeedbackStatus.New, AppConstants.FeedbackStatus.Processing, AppConstants.FeedbackStatus.Done];

    private async Task<bool> IsAdmin() =>
        (await authorization.AuthorizeAsync(User, AppConstants.Policies.Admin)).Succeeded;

    [AllowAnonymous, HttpGet("/admin-preview/feedback")]
    public async Task<IActionResult> Index(string? q, string? status, int page, CancellationToken ct)
    {
        if (!await IsAdmin())
            return View(AdminFeedbackList.Empty("Giao diện mẫu. Đăng nhập quản trị để xem phản hồi thật."));
        try
        {
            status = Statuses.Contains(status) ? status! : "all";
            var baseq = db.Feedback.AsNoTracking().Where(f => !f.IsDeleted);

            int cNew = await baseq.CountAsync(f => f.Status == AppConstants.FeedbackStatus.New, ct);
            int cProc = await baseq.CountAsync(f => f.Status == AppConstants.FeedbackStatus.Processing, ct);
            int cDone = await baseq.CountAsync(f => f.Status == AppConstants.FeedbackStatus.Done, ct);
            var byCat = (await baseq.GroupBy(f => f.Category)
                    .Select(g => new { Cat = g.Key, Count = g.Count() })
                    .OrderByDescending(x => x.Count).ToListAsync(ct))
                .Select(x => new FeedbackCat(x.Cat, x.Count)).ToList();

            var query = baseq;
            if (status != "all") query = query.Where(f => f.Status == status);
            if (!string.IsNullOrWhiteSpace(q)) { var term = q.Trim(); query = query.Where(f => EF.Functions.ILike(f.Content, $"%{term}%")); }

            int total = await query.CountAsync(ct);
            int pages = Math.Max(1, (int)Math.Ceiling(total / (double)PageSize));
            page = Math.Clamp(page < 1 ? 1 : page, 1, pages);

            var rows = await query.OrderByDescending(f => f.CreatedAt)
                .Skip((page - 1) * PageSize).Take(PageSize)
                .Join(db.Users, f => f.UserId, u => u.UserId, (f, u) => new { f, name = u.DisplayName })
                .Select(x => new AdminFeedbackRow(x.f.Id, x.name ?? $"User #{x.f.UserId}", x.f.Category, x.f.Content, x.f.Status, x.f.CreatedAt))
                .ToListAsync(ct);

            return View(new AdminFeedbackList(rows, cNew, cProc, cDone, byCat, page, pages, total, q, status, true, null));
        }
        catch (Exception ex) when (ex is NpgsqlException or TimeoutException)
        {
            return View(AdminFeedbackList.Empty("Không đọc được cơ sở dữ liệu."));
        }
    }

    [AllowAnonymous, HttpGet("/admin-preview/feedback/details")]
    public async Task<IActionResult> Details(long id, CancellationToken ct)
    {
        if (!await IsAdmin())
            return View(AdminFeedbackDetail.Empty("Giao diện mẫu. Đăng nhập quản trị để xem chi tiết phản hồi."));
        try
        {
            var r = await db.Feedback.AsNoTracking().Where(f => f.Id == id && !f.IsDeleted)
                .Join(db.Users, f => f.UserId, u => u.UserId, (f, u) => new { f, name = u.DisplayName })
                .FirstOrDefaultAsync(ct);
            if (r is null) return View(AdminFeedbackDetail.Empty("Không tìm thấy phản hồi."));
            return View(new AdminFeedbackDetail(r.f.Id, r.name ?? $"User #{r.f.UserId}", r.f.UserId, r.f.Category, r.f.Content,
                r.f.Status, r.f.AdminNote, r.f.CreatedAt, r.f.UpdatedAt, true, null));
        }
        catch (Exception ex) when (ex is NpgsqlException or TimeoutException)
        {
            return View(AdminFeedbackDetail.Empty("Không đọc được cơ sở dữ liệu."));
        }
    }

    [HttpPost("/admin/feedback/status")]
    public async Task<IActionResult> SetStatus(long id, string status, CancellationToken ct)
    {
        if (!Statuses.Contains(status)) { Flash("Trạng thái không hợp lệ.", true); return RedirectToAction(nameof(Details), new { id }); }
        try
        {
            var count = await db.Feedback.Where(f => f.Id == id && !f.IsDeleted).ExecuteUpdateAsync(s => s
                .SetProperty(f => f.Status, status).SetProperty(f => f.UpdatedAt, DateTime.UtcNow), ct);
            if (count == 1)
            {
                Audit(db, "feedback.status", $"Đổi trạng thái phản hồi #{id} → {AdminFeedbackList.StatusInfo(status).Label}");
                await db.SaveChangesAsync(ct);
            }
            Flash(count == 1 ? "Đã đổi trạng thái phản hồi." : "Không tìm thấy phản hồi.", count != 1);
        }
        catch (Exception ex) when (ex is DbUpdateException or NpgsqlException or TimeoutException)
        { Flash("Không thể cập nhật trạng thái.", true); }
        return RedirectToAction(nameof(Details), new { id });
    }

    [HttpPost("/admin/feedback/note")]
    public async Task<IActionResult> SaveNote(long id, string? note, CancellationToken ct)
    {
        note = note?.Trim();
        if (note is { Length: > 2000 }) { Flash("Ghi chú tối đa 2000 ký tự.", true); return RedirectToAction(nameof(Details), new { id }); }
        try
        {
            var count = await db.Feedback.Where(f => f.Id == id && !f.IsDeleted).ExecuteUpdateAsync(s => s
                .SetProperty(f => f.AdminNote, note).SetProperty(f => f.UpdatedAt, DateTime.UtcNow), ct);
            if (count == 1)
            {
                Audit(db, "feedback.note", $"Ghi chú xử lý phản hồi #{id}");
                await db.SaveChangesAsync(ct);
            }
            Flash(count == 1 ? "Đã lưu ghi chú." : "Không tìm thấy phản hồi.", count != 1);
        }
        catch (Exception ex) when (ex is DbUpdateException or NpgsqlException or TimeoutException)
        { Flash("Không thể lưu ghi chú.", true); }
        return RedirectToAction(nameof(Details), new { id });
    }
}
