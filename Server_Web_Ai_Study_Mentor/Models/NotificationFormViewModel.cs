using System.ComponentModel.DataAnnotations;
using Server_Web_Ai_Study_Mentor.Helpers;

namespace Server_Web_Ai_Study_Mentor.Models;

/// <summary>Form tạo / sửa thông báo (ADM04.02, sơ đồ 07 bước 1: type, title, body, gửi ngay / hẹn giờ).</summary>
public class NotificationFormViewModel
{
    /// <summary>Có khi sửa: id của nhóm (<c>NotificationGroupDto.Id</c>).</summary>
    public long? Id { get; set; }

    [Required(ErrorMessage = "Vui lòng chọn loại thông báo")]
    public string Type { get; set; } = AppConstants.NotificationType.System;

    [Required(ErrorMessage = "Vui lòng nhập tiêu đề")]
    [StringLength(150, ErrorMessage = "Tiêu đề tối đa 150 ký tự")]
    public string Title { get; set; } = "";

    [Required(ErrorMessage = "Vui lòng nhập nội dung")]
    [StringLength(1000, ErrorMessage = "Nội dung tối đa 1000 ký tự")]
    public string Body { get; set; } = "";

    /// <summary>true ⇒ gửi ngay; false ⇒ hẹn giờ ở <see cref="ScheduledAt"/>.</summary>
    public bool SendNow { get; set; } = true;

    /// <summary>Giờ Việt Nam (ô <c>datetime-local</c>); bắt buộc và phải ở tương lai khi hẹn giờ.</summary>
    public DateTime? ScheduledAt { get; set; }

    /// <summary>Chỉ để hiển thị: số học sinh đang hoạt động sẽ nhận.</summary>
    public int RecipientCount { get; set; }
}
