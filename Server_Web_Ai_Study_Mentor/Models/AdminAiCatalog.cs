namespace Server_Web_Ai_Study_Mentor.Models;

/// <summary>Một model trong danh mục kèm số liệu sử dụng trong kỳ đang chọn và khóa API đã che.</summary>
public record AdminModelRow(
    long Id, string Provider, string Model, string BaseUrl, decimal Input, decimal Output, decimal PerReq,
    bool HasKey, string KeyTail, int Calls, int Ok, long InTok, long OutTok, decimal Cost)
{
    public int Okrate => Calls == 0 ? 0 : (int)Math.Round(Ok * 100.0 / Calls);
    public decimal AvgCost => Calls == 0 ? 0 : Cost / Calls;
}

/// <summary>Gom theo nhà cung cấp · model · khóa · chức năng · trạng thái cho bảng chi tiết.</summary>
public record ApiActivity(string Provider, string Model, string? KeyRef, string Feature, string Status, int Calls, long Input, long Output, decimal Cost);

/// <summary>Một cột trên biểu đồ thời gian (giờ/ngày/tuần/tháng/năm).</summary>
public record TimeBucket(string Label, int Calls, int Ok, int Err, long Tokens, decimal Cost);

public record AdminAiCatalog(
    List<AdminModelRow> Models, Dictionary<string, string> Settings, List<ApiActivity> Activity,
    List<TimeBucket> Series, string Period, bool Live, string? Notice,
    string? From = null, string? To = null)
{
    public bool IsCustom => !string.IsNullOrEmpty(From) && !string.IsNullOrEmpty(To);
    public int TotalCalls => Series.Sum(b => b.Calls);
    public int TotalOk => Series.Sum(b => b.Ok);
    public int TotalErr => Series.Sum(b => b.Err);
    public long TotalTokens => Series.Sum(b => b.Tokens);
    public decimal TotalCost => Series.Sum(b => b.Cost);
    public int Okrate => TotalCalls == 0 ? 0 : (int)Math.Round(TotalOk * 100.0 / TotalCalls);

    public static readonly (string Key, string Label)[] Periods =
        [("hour", "Giờ"), ("day", "Ngày"), ("week", "Tuần"), ("month", "Tháng"), ("year", "Năm")];

    public string PeriodLabel => IsCustom ? $"{From} → {To}" : Periods.FirstOrDefault(p => p.Key == Period).Label ?? "Ngày";

    public static AdminAiCatalog Defaults(string notice) => new([
        new(0, "deepseek", "deepseek-v4.1-flash", "https://api.deepseek.com/v1", 0, 0, 0, false, "", 0, 0, 0, 0, 0),
        new(0, "openai", "gpt-4o-mini", "https://api.openai.com/v1", 0, 0, 0, false, "", 0, 0, 0, 0, 0),
        new(0, "gemini", "gemini-2.5-flash-image", "https://generativelanguage.googleapis.com/v1", 0, 0, 0.001m, false, "", 0, 0, 0, 0, 0)
    ], new() {
        ["ai.primary_provider"] = "deepseek", ["ai.primary_model"] = "deepseek-v4.1-flash",
        ["ai.fallback_provider"] = "openai", ["ai.fallback_model"] = "gpt-4o-mini",
        ["ai.image_provider"] = "gemini", ["ai.image_model"] = "gemini-2.5-flash-image"
    }, [], [], "day", false, notice);

    /// <summary>Các vị trí gọi của app mà model này đang được gán (primary/fallback/image).</summary>
    public IEnumerable<string> Slots(AdminModelRow row) =>
        Helpers.AppConstants.SettingKeys.AiSlots.Where(slot =>
            Settings.GetValueOrDefault($"ai.{slot}_provider") == row.Provider &&
            Settings.GetValueOrDefault($"ai.{slot}_model") == row.Model);
}
