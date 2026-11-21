using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

// UI preview only. GET views with static sample content; no authentication or data operations.
[AllowAnonymous]
[ApiExplorerSettings(IgnoreApi = true)]
public class UserController : Controller
{
    [HttpGet("/admin-preview/users")]
    public IActionResult Index() => View();

    [HttpGet("/admin-preview/users/details")]
    public IActionResult Details() => View();
}
