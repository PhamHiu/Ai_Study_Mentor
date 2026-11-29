using System.ComponentModel.DataAnnotations;

namespace Server_Web_Ai_Study_Mentor.Models;

/// <summary>Trang <c>/AiConfig</c>: danh sách <c>ai_models</c> (khóa đã che) + model đang chọn cho 3 vị trí.</summary>
public class AiConfigViewModel
{
    public List<AiModelRowViewModel> Models { get; set; } = [];
    /// <summary>Vị trí (<c>primary</c> / <c>fallback</c> / <c>image</c>) ⇒ <c>model_id</c> đang chọn (null: cấu hình không khớp model nào).</summary>
    public Dictionary<string, long?> Slots { get; set; } = [];
}

public record AiModelRowViewModel(long ModelId, string Provider, string Model, string BaseUrl, string MaskedKey,
    decimal InputPricePer1M, decimal OutputPricePer1M);

/// <summary>Form thêm / sửa 1 model. Khóa chỉ ghi: để trống khi sửa ⇒ giữ khóa cũ; không bao giờ hiện lại bản rõ.</summary>
public record AiModelFormViewModel
{
    public long? ModelId { get; set; }

    [Required(ErrorMessage = "Vui lòng nhập provider"), StringLength(20, ErrorMessage = "Provider tối đa 20 ký tự")]
    public string Provider { get; set; } = "";

    [Required(ErrorMessage = "Vui lòng nhập tên model"), StringLength(60, ErrorMessage = "Model tối đa 60 ký tự")]
    public string Model { get; set; } = "";

    [Required(ErrorMessage = "Vui lòng nhập Base URL"), StringLength(500)]
    public string BaseUrl { get; set; } = "https://api.vilao.ai/v1";

    /// <summary>Khóa mới (bản rõ, chỉ đi 1 chiều vào server). Trống ⇒ giữ khóa cũ.</summary>
    public string? ApiKey { get; set; }

    [Range(0, 999999, ErrorMessage = "Giá phải ≥ 0")]
    public decimal InputPricePer1M { get; set; }

    [Range(0, 999999, ErrorMessage = "Giá phải ≥ 0")]
    public decimal OutputPricePer1M { get; set; }

    /// <summary>Chỉ để hiển thị khi sửa: <c>••••1234</c>.</summary>
    public string? MaskedKey { get; set; }
}

/// <summary>Chọn model cho 3 vị trí AI; null ⇒ giữ nguyên vị trí đó.</summary>
public class AiSlotsFormViewModel
{
    public long? Primary { get; set; }
    public long? Fallback { get; set; }
    public long? Image { get; set; }
}
