using FirebaseAdmin;
using FirebaseAdmin.Messaging;
using Google.Apis.Auth.OAuth2;
using Server_Web_Ai_Study_Mentor.Interfaces.Integrations;

namespace Server_Web_Ai_Study_Mentor.Integrations;

/// <summary>
/// <see cref="IPushSender"/> bằng thư viện <c>FirebaseAdmin</c> (FCM HTTP v1). Khóa service account đọc từ file ở
/// <c>Firebase:CredentialPath</c> (User Secrets, không commit — 05 Mục 4). Đăng ký Singleton: khởi tạo Firebase 1 lần.
/// Chưa cấu hình đường dẫn ⇒ mọi lần gửi trả <see cref="PushResult.RetryLater"/> và ghi log cảnh báo.
/// </summary>
public class FcmPushSender(IConfiguration config, ILogger<FcmPushSender> logger) : IPushSender
{
    private readonly Lock _gate = new();
    private FirebaseMessaging? _messaging;
    private bool _warned;

    public async Task<PushResult> SendAsync(string fcmToken, string title, string body, string type, CancellationToken ct = default)
    {
        var messaging = GetMessaging();
        if (messaging is null) return PushResult.RetryLater;

        // App gửi lên registration token (FirebaseMessaging.getToken) ⇒ dùng Token. FirebaseAdmin 3.7 gợi ý chuyển sang
        // Fid (Firebase Installation ID) — chỉ đổi khi app đổi sang gửi FID.
#pragma warning disable CS0618
        var message = new Message
        {
            Token = fcmToken,
            // Khóa = AppConstants.Notification.DATA_* của app (title, body, type)
            Data = new Dictionary<string, string> { ["title"] = title, ["body"] = body, ["type"] = type },
            // Tin chỉ có data cần ưu tiên cao để Android đánh thức app khi đang ở nền
            Android = new AndroidConfig { Priority = Priority.High }
        };
#pragma warning restore CS0618

        try
        {
            await messaging.SendAsync(message, ct);
            return PushResult.Sent;
        }
        catch (FirebaseMessagingException e) when (e.MessagingErrorCode is MessagingErrorCode.Unregistered
                                                       or MessagingErrorCode.SenderIdMismatch
                                                       or MessagingErrorCode.InvalidArgument)
        {
            // Payload do server dựng cố định ⇒ INVALID_ARGUMENT ở đây là token sai định dạng
            logger.LogInformation("FCM token không còn hợp lệ ({Code})", e.MessagingErrorCode);
            return PushResult.InvalidToken;
        }
        catch (Exception e) when (e is FirebaseException or HttpRequestException or TaskCanceledException && !ct.IsCancellationRequested)
        {
            logger.LogWarning(e, "Gửi FCM lỗi tạm thời — sẽ thử lại ở lượt sau");
            return PushResult.RetryLater;
        }
    }

    private FirebaseMessaging? GetMessaging()
    {
        if (_messaging is not null) return _messaging;
        lock (_gate)
        {
            if (_messaging is not null) return _messaging;
            var path = config["Firebase:CredentialPath"];
            if (string.IsNullOrWhiteSpace(path) || !File.Exists(path))
            {
                if (!_warned)
                    logger.LogWarning("Chưa cấu hình Firebase:CredentialPath (hoặc không thấy file) — chưa gửi được push, thông báo giữ trạng thái scheduled");
                _warned = true;
                return null;
            }
            var app = FirebaseApp.DefaultInstance ?? FirebaseApp.Create(new AppOptions
            {
                Credential = CredentialFactory.FromFile<ServiceAccountCredential>(path).ToGoogleCredential()
            });
            _messaging = FirebaseMessaging.GetMessaging(app);
            return _messaging;
        }
    }
}
