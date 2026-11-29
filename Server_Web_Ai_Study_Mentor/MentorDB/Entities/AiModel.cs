namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Bảng <c>ai_models</c> (10_Co_So_Du_Lieu.md, Mục 2 — bảng 17): model + nhà cung cấp AI + giá token. Chỉ server, không đồng bộ.
/// Dùng để ghép <c>ai.&lt;vị trí&gt;_base_url</c> / <c>_api_key</c> cho <c>GET /config</c> và tính <c>ai_usage_logs.cost_usd</c>.
/// </summary>
public class AiModel
{
    public long ModelId { get; set; }
    /// <summary>= <c>ai_usage_logs.provider</c> app gửi (vd <c>deepseek</c>, <c>vilao</c>).</summary>
    public string Provider { get; set; } = null!;
    /// <summary>= <c>ai_usage_logs.model</c> (vd <c>deepseek-v4.1-flash</c>).</summary>
    public string Model { get; set; } = null!;
    /// <summary>Endpoint chuẩn OpenAI, vd <c>https://api.vilao.ai/v1</c>.</summary>
    public string BaseUrl { get; set; } = null!;
    public string ApiKey { get; set; } = "";
    /// <summary>USD / 1 triệu token vào.</summary>
    public decimal InputPricePer1M { get; set; }
    /// <summary>USD / 1 triệu token ra.</summary>
    public decimal OutputPricePer1M { get; set; }
    /// <summary>USD cho mỗi lần tạo ảnh (feature <c>image_generation</c>) — API ảnh tính theo request, không theo token.</summary>
    public decimal PricePerRequest { get; set; }
}
