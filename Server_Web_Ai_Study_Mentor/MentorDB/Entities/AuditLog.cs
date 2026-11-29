using System.ComponentModel.DataAnnotations;

namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// Nhật ký kiểm toán thao tác quản trị (bảng <c>audit_logs</c>): chỉ ghi thêm, không sửa/không xóa.
/// Lưu ID admin đã thao tác, loại thao tác, mô tả và thời điểm (UTC). Dùng cho đối soát khóa tài khoản,
/// thêm/sửa/xóa model, đổi giá, xử lý phản hồi.
/// </summary>
public class AuditLog
{
    public long Id { get; set; }
    /// <summary><c>users.user_id</c> của admin thực hiện thao tác.</summary>
    public long AdminId { get; set; }
    /// <summary>Ảnh chụp tên/email admin lúc thao tác, để vẫn đọc được khi tài khoản đổi.</summary>
    [MaxLength(120)] public string Actor { get; set; } = "";
    /// <summary>Mã thao tác, vd <c>user.lock</c>, <c>model.add</c>, <c>model.delete</c>, <c>model.price</c>, <c>feedback.status</c>.</summary>
    [MaxLength(40)] public string Action { get; set; } = "";
    /// <summary>Mô tả người đọc hiểu được, vd “Khóa tài khoản #123 (an@example.com)”.</summary>
    [MaxLength(400)] public string Summary { get; set; } = "";
    public DateTime CreatedAt { get; set; }
}
