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

    /// <summary>Thông báo hiện 1 lần ở trang kế tiếp (<c>Partials/_AlertMessage</c>).</summary>
    protected void Flash(string message, bool error = false) => TempData[error ? "Error" : "Success"] = message;
}
