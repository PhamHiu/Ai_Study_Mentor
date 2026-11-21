using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

// UI preview only. GET views with static sample content; no authentication or data operations.
[AllowAnonymous]
[ApiExplorerSettings(IgnoreApi = true)]
public class FeedbackController : Controller
{
    [HttpGet("/admin-preview/feedback")]
    public IActionResult Index() => View();

    [HttpGet("/admin-preview/feedback/details")]
    public IActionResult Details() => View();
}
