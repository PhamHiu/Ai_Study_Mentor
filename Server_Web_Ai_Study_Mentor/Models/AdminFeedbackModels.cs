namespace Server_Web_Ai_Study_Mentor.Models;

public record FeedbackCat(string Cat, int Count);
public record AdminFeedbackRow(long Id, string Sender, string Category, string Content, string Status, System.DateTime CreatedAt);

public record AdminFeedbackList(
    List<AdminFeedbackRow> Rows, int NewCount, int Processing, int Done, List<FeedbackCat> ByCat,
    int Page, int Pages, int Total, string? Q, string StatusFilter, bool Live, string? Notice)
{
    public static AdminFeedbackList Empty(string notice) => new([], 0, 0, 0, [], 1, 1, 0, null, "all", false, notice);

    public static (string Label, string Tag) StatusInfo(string s) => s switch
    {
        "new" => ("Chưa xử lý", "warn"), "processing" => ("Đang xử lý", "info"), "done" => ("Đã hoàn thành", "ok"), _ => (s, "")
    };
}

public record AdminFeedbackDetail(
    long Id, string Sender, long UserId, string Category, string Content, string Status, string? Note,
    System.DateTime CreatedAt, System.DateTime UpdatedAt, bool Live, string? Notice)
{
    public static AdminFeedbackDetail Empty(string notice) =>
        new(0, "—", 0, "", "", "new", null, System.DateTime.UtcNow, System.DateTime.UtcNow, false, notice);
}
