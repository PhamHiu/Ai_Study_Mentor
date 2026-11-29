using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Server_Web_Ai_Study_Mentor.Helpers;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

/// <summary>Gốc của trang Web Admin: Cookie + policy <c>Admin</c>, chống CSRF cho mọi POST (05 Mục 3, 8).</summary>
[Authorize(Policy = AppConstants.Policies.Admin)]
[AutoValidateAntiforgeryToken]
[ApiExplorerSettings(IgnoreApi = true)]
public abstract class AdminBaseController : Controller
{
    /// <summary><c>users.user_id</c> của Admin đang đăng nhập.</summary>
    protected long CurrentAdminId => User.GetUserId();

    /// <summary>Nhãn admin (email) lưu kèm nhật ký kiểm toán.</summary>
    protected string AdminActor => User.Identity?.Name ?? $"admin#{CurrentAdminId}";

    /// <summary>Thông báo hiện 1 lần ở trang kế tiếp (<c>Partials/_AlertMessage</c>).</summary>
    protected void Flash(string message, bool error = false) => TempData[error ? "Error" : "Success"] = message;

    /// <summary>Thêm một dòng nhật ký kiểm toán (chỉ ghi thêm). Người gọi gọi SaveChanges để lưu.</summary>
    protected void Audit(MentorDB.MentorDbContext db, string action, string summary) =>
        db.AuditLogs.Add(new MentorDB.Entities.AuditLog
        {
            AdminId = CurrentAdminId,
            Actor = AdminActor,
            Action = action,
            Summary = summary.Length > 400 ? summary[..400] : summary,
            CreatedAt = DateTime.UtcNow,
        });
}
