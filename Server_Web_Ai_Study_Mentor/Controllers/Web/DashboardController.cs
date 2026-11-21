using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

// UI preview only. GET views with static sample content; no authentication or data operations.
[AllowAnonymous]
[ApiExplorerSettings(IgnoreApi = true)]
public class DashboardController : Controller
{
    [HttpGet("/admin-preview/dashboard")]
    public IActionResult Index() => View();
}
