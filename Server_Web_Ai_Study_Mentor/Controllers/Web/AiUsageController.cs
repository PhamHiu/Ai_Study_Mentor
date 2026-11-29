using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

// UI preview only. GET views with static sample content; no authentication or data operations.
[AllowAnonymous]
[ApiExplorerSettings(IgnoreApi = true)]
public class AiUsageController : Controller
{
    [HttpGet]
    public IActionResult Index() => Redirect("/admin-preview/ai");

    [HttpGet("/admin-preview/ai/errors")]
    public IActionResult Errors() => View();

    [HttpGet("/admin-preview/ai/quota")]
    public IActionResult Quota() => View();
}

