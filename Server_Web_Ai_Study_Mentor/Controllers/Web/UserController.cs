using Microsoft.AspNetCore.Mvc;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

/// <summary>Quản lý người dùng — ADM02.01–02.05 (05 Mục 6). Chỉ Admin đã đăng nhập; chỉ thao tác tài khoản học sinh.</summary>
public class UserController(IUserService userService) : AdminBaseController
{
    [HttpGet]
    public async Task<IActionResult> Index(string? q, string? status, string? edu, string? sort, int page = 1, CancellationToken ct = default) =>
        View(await userService.GetListAsync(q, status, edu, sort, page, ct));

    [HttpGet]
    public async Task<IActionResult> Details(long id, CancellationToken ct)
    {
        var user = await userService.GetDetailAsync(id, ct);
        return user is null ? NotFound() : View(user);
    }

    [HttpPost]
    public Task<IActionResult> Lock(long id, CancellationToken ct) => SetLockedAsync(id, true, ct);

    [HttpPost]
    public Task<IActionResult> Unlock(long id, CancellationToken ct) => SetLockedAsync(id, false, ct);

    private async Task<IActionResult> SetLockedAsync(long id, bool locked, CancellationToken ct)
    {
        try
        {
            await userService.SetLockedAsync(id, locked, ct);
            Flash(locked ? "Đã khóa tài khoản." : "Đã mở khóa tài khoản.");
        }
        catch (AppException e)
        {
            Flash(e.Message, error: true);
        }
        return RedirectToAction(nameof(Details), new { id });
    }
}
