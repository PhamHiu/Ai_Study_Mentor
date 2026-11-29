namespace Server_Web_Ai_Study_Mentor.Models;

public record SubjectBar(string Subject, int Count);
public record FeatureUse(string Feature, int Users, int Calls);

public record ReportVm(
    string Range, long NewUsers, long Questions, long Games, int ActiveUsers,
    List<DashPoint> Trend, List<SubjectBar> Subjects, List<FeatureUse> Features, bool Live, string? Notice,
    string? From = null, string? To = null)
{
    public static readonly (string Key, string Label)[] Ranges = [("30", "30 ngày"), ("90", "90 ngày"), ("year", "Theo năm")];
    public bool IsCustom => !string.IsNullOrEmpty(From) && !string.IsNullOrEmpty(To);
    public string RangeLabel => IsCustom ? $"{From} → {To}" : Ranges.FirstOrDefault(r => r.Key == Range).Label ?? "30 ngày";

    public static ReportVm Defaults(string notice) => new("30", 0, 0, 0, 0, [], [], [], false, notice);
}
