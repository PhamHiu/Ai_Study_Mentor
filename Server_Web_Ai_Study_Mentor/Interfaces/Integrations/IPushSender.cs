namespace Server_Web_Ai_Study_Mentor.Interfaces.Integrations;

/// <summary>Kết quả gửi 1 tin push (sơ đồ 07_seq_fcm_notification, bước 13–20).</summary>
public enum PushResult
{
    /// <summary>FCM nhận tin (200 + message_id).</summary>
    Sent,
    /// <summary>Token không còn dùng được (<c>UNREGISTERED</c>…) ⇒ xóa <c>users.fcm_token</c>.</summary>
    InvalidToken,
    /// <summary>Lỗi tạm (5xx, mất kết nối) hoặc chưa cấu hình Firebase ⇒ giữ <c>scheduled</c>, lượt job sau gửi lại.</summary>
    RetryLater
}

/// <summary>Gửi push tới 1 máy qua FCM (05 Mục 3: <c>Integrations/FcmPushSender.cs</c>). Chỉ Service gọi (luật L3).</summary>
public interface IPushSender
{
    /// <summary>
    /// Gửi tin <b>chỉ có <c>data</c></b> (<c>title</c>, <c>body</c>, <c>type</c>) để app tự lọc theo công tắc và chọn channel
    /// (06 Mục 9.4 — <c>AppFirebaseMessagingService</c>). Không ném lỗi: mọi lỗi đổi thành <see cref="PushResult"/>.
    /// </summary>
    Task<PushResult> SendAsync(string fcmToken, string title, string body, string type, CancellationToken ct = default);
}
