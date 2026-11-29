using Server_Web_Ai_Study_Mentor.Models;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Services;

/// <summary>Web Admin <c>/AiConfig</c>: quản lý <c>ai_models</c> + chọn model cho 3 vị trí AI. Lỗi nhập ⇒ <c>AppException</c> 400.</summary>
public interface IAiConfigService
{
    Task<AiConfigViewModel> GetAsync(CancellationToken ct = default);

    /// <summary>Form sửa (khóa không trả về, chỉ bản che); không có ⇒ null.</summary>
    Task<AiModelFormViewModel?> GetFormAsync(long modelId, CancellationToken ct = default);

    /// <summary>Thêm (<c>ModelId</c> null) hoặc sửa ⇒ <c>model_id</c>. Khóa mới lưu mã hóa; khóa trống khi sửa ⇒ giữ cũ.</summary>
    Task<long> SaveModelAsync(AiModelFormViewModel form, CancellationToken ct = default);

    /// <summary>Ghi <c>ai.&lt;vị trí&gt;_provider/_model</c> theo model đã chọn ⇒ trigger tăng <c>config.version</c>.</summary>
    Task SetSlotsAsync(long adminId, AiSlotsFormViewModel form, CancellationToken ct = default);
}
