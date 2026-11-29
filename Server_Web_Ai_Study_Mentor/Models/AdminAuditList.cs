namespace Server_Web_Ai_Study_Mentor.Models;

public record AuditRow(long Id, long AdminId, string Actor, string Action, string Summary, DateTime CreatedAt);

public record AdminAuditList(List<AuditRow> Rows, int Page, int Pages, int Total, string Action, List<string> Actions, bool Live, string? Notice)
{
    public static AdminAuditList Empty(string notice) => new([], 1, 1, 0, "all", [], false, notice);

    public static string ActionLabel(string a) => a switch
    {
        "user.lock" => "Khóa tài khoản", "user.unlock" => "Mở khóa tài khoản",
        "model.add" => "Thêm model", "model.edit" => "Sửa model", "model.delete" => "Xóa model", "model.price" => "Đổi giá model",
        "feedback.status" => "Đổi trạng thái phản hồi", "feedback.note" => "Ghi chú phản hồi",
        _ => a
    };
}
