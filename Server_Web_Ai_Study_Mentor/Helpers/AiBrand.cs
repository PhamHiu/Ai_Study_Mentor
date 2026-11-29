namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>
/// Nhãn hiển thị cho model AI trong trang quản trị. Giá trị thật của
/// <c>provider</c>/<c>model</c> trong DB là khóa ghép với app_settings và nhật ký nên không đổi;
/// các hàm này chỉ dựng tên gọn để hiển thị, bỏ tiền tố cổng trung chuyển và tên nhà trung chuyển.
/// </summary>
public static class AiBrand
{
    /// <summary>Bỏ tiền tố định tuyến của cổng (vd <c>vgpt/gpt-6.1-sol</c> ⇒ <c>gpt-6.1-sol</c>).</summary>
    public static string Model(string model)
    {
        if (string.IsNullOrWhiteSpace(model)) return model ?? "";
        var slash = model.LastIndexOf('/');
        return slash >= 0 && slash < model.Length - 1 ? model[(slash + 1)..] : model;
    }

    /// <summary>Suy ra nhà cung cấp gốc từ mã model; nếu không rõ thì dùng provider (đã lọc tên cổng trung chuyển).</summary>
    public static string Provider(string provider, string model)
    {
        var m = (model ?? "").ToLowerInvariant();
        if (m.Contains("gpt") || m.Contains("openai")) return "OpenAI";
        if (m.Contains("gemini")) return "Google Gemini";
        if (m.Contains("deepseek")) return "DeepSeek";
        if (m.Contains("claude")) return "Anthropic";
        if (m.Contains("llama")) return "Meta Llama";
        if (m.Contains("qwen")) return "Qwen";
        if (m.Contains("grok")) return "xAI";
        var p = (provider ?? "").ToLowerInvariant();
        return p is "vilao" or "gateway" or "proxy" ? "AI Gateway" : (provider ?? "");
    }
}
