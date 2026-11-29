namespace Server_Web_Ai_Study_Mentor.Models;

/// <summary>Một cột trên biểu đồ xu hướng: hỏi đáp (chat...) và game/luyện tập.</summary>
public record DashPoint(string Label, int Chat, int Game);

/// <summary>Lượt gọi AI theo chức năng trong kỳ.</summary>
public record FeatureBar(string Feature, int Calls);

public record DashboardVm(
    string RangeKey, bool IsYear,
    long TotalUsers, long NewUsers, int LockedUsers, int ActiveUsers,
    long Questions, int Calls, int Errors, decimal Cost,
    List<DashPoint> Trend, List<FeatureBar> Features,
    int FeedbackOpen, int AiErrors24, int Scheduled,
    bool Live, string? Notice, string? From = null, string? To = null)
{
    public double ErrRate => Calls == 0 ? 0 : Math.Round(Errors * 100.0 / Calls, 2);
    public int Okrate => Calls == 0 ? 0 : (int)Math.Round((Calls - Errors) * 100.0 / Calls);

    public bool IsCustom => !string.IsNullOrEmpty(From) && !string.IsNullOrEmpty(To);

    public static readonly (string Key, string Label)[] Ranges =
        [("7", "7 ngày"), ("14", "14 ngày"), ("30", "30 ngày"), ("year", "Theo năm")];

    public string RangeLabel => IsCustom ? $"{From} → {To}" : Ranges.FirstOrDefault(r => r.Key == RangeKey).Label ?? "14 ngày";

    public static DashboardVm Defaults(string notice) => new(
        "14", false, 0, 0, 0, 0, 0, 0, 0, 0, [], [], 0, 0, 0, false, notice);
}
