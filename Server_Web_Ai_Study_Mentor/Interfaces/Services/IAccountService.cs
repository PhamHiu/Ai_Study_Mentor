namespace Server_Web_Ai_Study_Mentor.Interfaces.Services;

/// <summary>Tài khoản của user đang gọi API (05 Mục 7).</summary>
public interface IAccountService
{
    /// <summary>Ghi <c>users.fcm_token</c>; gửi lại cùng token không sao.</summary>
    Task UpdateFcmTokenAsync(long userId, string fcmToken, CancellationToken ct = default);
}
