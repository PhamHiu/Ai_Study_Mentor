using Server_Web_Ai_Study_Mentor.DTOs.Account;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Services;

/// <summary>Xác thực (05 Mục 7). Đợt này: tra user cho JWT của app. Đợt sau: Admin đăng nhập qua Supabase Auth.</summary>
public interface IAuthService
{
    /// <summary>Tra <c>auth_user_id</c> (= <c>sub</c> của JWT) ⇒ user; chưa có dòng <c>users</c> ⇒ <c>null</c>.</summary>
    Task<AuthUserDto?> FindByAuthUserIdAsync(Guid authUserId, CancellationToken ct = default);
}
