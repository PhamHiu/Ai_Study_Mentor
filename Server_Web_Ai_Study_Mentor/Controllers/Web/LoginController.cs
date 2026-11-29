using System.Security.Claims;
using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.Authentication.Cookies;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Server_Web_Ai_Study_Mentor.DTOs.Account;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.Models;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

/// <summary>Admin đăng nhập / đăng xuất (05 Mục 6, 8): Supabase Auth kiểm mật khẩu ⇒ role admin ⇒ Cookie.</summary>
[AllowAnonymous]
[AutoValidateAntiforgeryToken]
[ApiExplorerSettings(IgnoreApi = true)]
public class LoginController(IAuthService authService) : Controller
{
    /// <summary>Chưa có Dashboard thật (giai đoạn 7) ⇒ đăng nhập xong vào trang Thông báo.</summary>
    private const string AfterLogin = "/Notification";

    [HttpGet]
    public IActionResult Index(string? returnUrl = null)
    {
        if (User.IsInRole(AppConstants.Roles.Admin)) return LocalRedirect(SafeReturn(returnUrl));
        return View(new LoginViewModel { ReturnUrl = returnUrl });
    }

    [HttpPost]
    public async Task<IActionResult> Index(LoginViewModel model, CancellationToken ct)
    {
        if (!ModelState.IsValid) return View(model);

        AuthUserDto? user;
        string? error = null;
        try
        {
            user = await authService.LoginAdminAsync(model.Email, model.Password, ct);
        }
        catch (AppException e)
        {
            user = null;
            error = e.Message;
        }
        catch (Exception e) when (e is HttpRequestException or Npgsql.NpgsqlException ||
                                  e is OperationCanceledException && !ct.IsCancellationRequested)
        {
            user = null;
            error = "Không thể kết nối tới Supabase để xác thực tài khoản quản trị. Vui lòng thử lại sau.";
            Response.StatusCode = StatusCodes.Status503ServiceUnavailable;
        }
        if (user is null)
        {
            ModelState.AddModelError("", error ?? "Email, mật khẩu không đúng hoặc tài khoản không có quyền quản trị.");
            model.Password = "";
            return View(model);
        }

        var identity = new ClaimsIdentity(
        [
            new Claim(AppConstants.Claims.UserId, user.UserId.ToString()),
            new Claim(ClaimTypes.Role, user.Role),
            new Claim(AppConstants.Claims.Status, user.Status),
            new Claim(ClaimTypes.Name, model.Email.Trim()),
        ], CookieAuthenticationDefaults.AuthenticationScheme);
        await HttpContext.SignInAsync(CookieAuthenticationDefaults.AuthenticationScheme, new ClaimsPrincipal(identity));
        return LocalRedirect(SafeReturn(model.ReturnUrl));
    }

    [HttpPost]
    public async Task<IActionResult> Logout()
    {
        await HttpContext.SignOutAsync(CookieAuthenticationDefaults.AuthenticationScheme);
        return RedirectToAction(nameof(Index));
    }

    private string SafeReturn(string? returnUrl) => Url.IsLocalUrl(returnUrl) ? returnUrl! : AfterLogin;
}
