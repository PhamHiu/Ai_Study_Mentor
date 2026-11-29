namespace Server_Web_Ai_Study_Mentor.Models;

public record SubjectBar(string Subject, int Count);
public record FeatureUse(string Feature, int Users, int Calls);

public record ReportVm(
    string Range, long NewUsers, long Questions, long Games, int ActiveUsers,
    List<DashPoint> Trend, List<SubjectBar> Subjects, List<FeatureUse> Features, bool Live, string? Notice)
{
    public static readonly (string Key, string Label)[] Ranges = [("30", "30 ngày"), ("90", "90 ngày"), ("year", "Theo năm")];
    public string RangeLabel => Ranges.FirstOrDefault(r => r.Key == Range).Label ?? "30 ngày";

    public static ReportVm Defaults(string notice) => new("30", 0, 0, 0, 0, [], [], [], false, notice);
}
