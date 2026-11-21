using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

// UI preview only. GET views with static sample content; no authentication or data operations.
[AllowAnonymous]
[ApiExplorerSettings(IgnoreApi = true)]
public class NotificationController : Controller
{
    [HttpGet("/admin-preview/notifications")]
    public IActionResult Index() => View();

    [HttpGet("/admin-preview/notifications/create")]
    public IActionResult Create() => View();

    [HttpGet("/admin-preview/notifications/edit")]
    public IActionResult Edit() => View();

    [HttpGet("/admin-preview/notifications/details")]
    public IActionResult Details() => View();
}
