using Microsoft.AspNetCore.Mvc;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.Models;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

/// <summary>Quản lý thông báo — ADM04.01–04.05 (05 Mục 6). Chỉ Admin đã đăng nhập.</summary>
public class NotificationController(INotificationService notificationService) : AdminBaseController
{
    [HttpGet]
    public async Task<IActionResult> Index(string? status, CancellationToken ct) =>
        View(await notificationService.GetListAsync(status, ct));

    [HttpGet]
    public async Task<IActionResult> Details(long id, CancellationToken ct)
    {
        var group = await notificationService.GetAsync(id, ct);
        return group is null ? NotFound() : View(group);
    }

    [HttpGet]
    public async Task<IActionResult> Create(CancellationToken ct)
    {
        var nowVn = VietnamTime.FromUtc(DateTime.UtcNow);
        return View(new NotificationFormViewModel
        {
            RecipientCount = await notificationService.CountRecipientsAsync(ct),
            ScheduledAt = nowVn.Date.AddHours(nowVn.Hour + 1) // gợi ý: đầu giờ kế tiếp
        });
    }

    [HttpPost]
    public async Task<IActionResult> Create(NotificationFormViewModel form, CancellationToken ct)
    {
        if (ModelState.IsValid)
        {
            try
            {
                var id = await notificationService.CreateAsync(CurrentAdminId, form, ct);
                Flash(form.SendNow ? "Đã tạo và gửi thông báo." : "Đã lên lịch thông báo.");
                return RedirectToAction(nameof(Details), new { id });
            }
            catch (AppException e)
            {
                ModelState.AddModelError("", e.Message);
            }
        }
        form.RecipientCount = await notificationService.CountRecipientsAsync(ct);
        return View(form);
    }

    [HttpGet]
    public async Task<IActionResult> Edit(long id, CancellationToken ct)
    {
        var group = await notificationService.GetAsync(id, ct);
        if (group is null) return NotFound();
        if (!group.Editable)
        {
            Flash("Thông báo đã gửi nên không sửa được.", error: true);
            return RedirectToAction(nameof(Details), new { id });
        }
        return View(new NotificationFormViewModel
        {
            Id = group.Id,
            Type = group.Type,
            Title = group.Title,
            Body = group.Body,
            SendNow = false,
            ScheduledAt = group.ScheduledAt is { } s ? VietnamTime.FromUtc(s) : null,
            RecipientCount = group.RecipientCount
        });
    }

    [HttpPost]
    public async Task<IActionResult> Edit(long id, NotificationFormViewModel form, CancellationToken ct)
    {
        form.Id = id;
        if (ModelState.IsValid)
        {
            try
            {
                await notificationService.UpdateAsync(id, form, ct);
                Flash(form.SendNow ? "Đã lưu và gửi thông báo." : "Đã lưu thay đổi.");
                return RedirectToAction(nameof(Details), new { id });
            }
            catch (AppException e)
            {
                ModelState.AddModelError("", e.Message);
            }
        }
        form.RecipientCount = (await notificationService.GetAsync(id, ct))?.RecipientCount ?? 0;
        return View(form);
    }

    [HttpPost]
    public async Task<IActionResult> Delete(long id, CancellationToken ct)
    {
        try
        {
            await notificationService.DeleteAsync(id, ct);
            Flash("Đã xóa thông báo.");
        }
        catch (AppException e)
        {
            Flash(e.Message, error: true);
        }
        return RedirectToAction(nameof(Index));
    }
}
