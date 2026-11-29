using Microsoft.AspNetCore.Mvc;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.Models;

namespace Server_Web_Ai_Study_Mentor.Controllers.Web;

/// <summary>
/// Cấu hình AI (AI qua server): model + Base URL + khóa (mã hóa, chỉ ghi) + chọn model cho 3 vị trí.
/// Đổi ở đây ⇒ lượt gọi AI kế tiếp của app dùng ngay, không cần build lại app.
/// </summary>
public class AiConfigController(IAiConfigService aiConfig) : AdminBaseController
{
    [HttpGet]
    public async Task<IActionResult> Index(CancellationToken ct) => View(await aiConfig.GetAsync(ct));

    [HttpGet]
    public IActionResult Create() => View("Form", new AiModelFormViewModel());

    [HttpPost]
    public Task<IActionResult> Create(AiModelFormViewModel form, CancellationToken ct) => SaveAsync(form with { ModelId = null }, ct);

    [HttpGet]
    public async Task<IActionResult> Edit(long id, CancellationToken ct) =>
        await aiConfig.GetFormAsync(id, ct) is { } form ? View("Form", form) : NotFound();

    [HttpPost]
    public Task<IActionResult> Edit(long id, AiModelFormViewModel form, CancellationToken ct) => SaveAsync(form with { ModelId = id }, ct);

    [HttpPost]
    public async Task<IActionResult> Slots(AiSlotsFormViewModel form, CancellationToken ct)
    {
        try
        {
            await aiConfig.SetSlotsAsync(CurrentAdminId, form, ct);
            Flash("Đã lưu model cho các vị trí AI.");
        }
        catch (AppException e)
        {
            Flash(e.Message, error: true);
        }
        return RedirectToAction(nameof(Index));
    }

    private async Task<IActionResult> SaveAsync(AiModelFormViewModel form, CancellationToken ct)
    {
        if (ModelState.IsValid)
        {
            try
            {
                await aiConfig.SaveModelAsync(form, ct);
                Flash(form.ModelId is null ? "Đã thêm model." : "Đã lưu model.");
                return RedirectToAction(nameof(Index));
            }
            catch (AppException e)
            {
                ModelState.AddModelError("", e.Message);
            }
        }
        // Không trả lại khóa vừa nhập vào form
        var masked = form.ModelId is { } id ? (await aiConfig.GetFormAsync(id, ct))?.MaskedKey : null;
        return View("Form", form with { ApiKey = null, MaskedKey = masked });
    }
}
