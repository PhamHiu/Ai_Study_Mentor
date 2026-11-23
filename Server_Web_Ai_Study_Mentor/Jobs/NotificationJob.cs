using Hangfire;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Jobs;

/// <summary>
/// Hangfire, mỗi phút (05 Mục 3 <c>Jobs/NotificationJob.cs</c>; sơ đồ 07 nhánh "Sending ... at the scheduled time"):
/// gửi các thông báo đã đến giờ hẹn và gửi lại các dòng lần trước lỗi tạm.
/// Phần tự tạo nhắc ôn / tổng kết (<c>ReminderService</c>, F38–F41) chưa làm.
/// </summary>
public class NotificationJob(INotificationService notificationService)
{
    public const string Id = "notification-send-due";

    /// <summary>Lượt trước chưa xong thì lượt này chờ (tối đa 5 phút) thay vì chạy song song.</summary>
    [DisableConcurrentExecution(timeoutInSeconds: 300)]
    [AutomaticRetry(Attempts = 0)] // lượt sau 1 phút tự xử lý lại, không cần Hangfire thử lại
    public Task RunAsync(CancellationToken ct) => notificationService.SendDueAsync(ct);
}
