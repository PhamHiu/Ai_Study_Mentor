using Server_Web_Ai_Study_Mentor.DTOs.Account;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Services;

/// <summary>Xác thực (05 Mục 7): tra user cho JWT của app · Admin đăng nhập qua Supabase Auth.</summary>
public interface IAuthService
{
    /// <summary>Tra <c>auth_user_id</c> (= <c>sub</c> của JWT) ⇒ user; chưa có dòng <c>users</c> ⇒ <c>null</c>.</summary>
    Task<AuthUserDto?> FindByAuthUserIdAsync(Guid authUserId, CancellationToken ct = default);

    /// <summary>
    /// Admin đăng nhập (05 Mục 8): Supabase Auth kiểm mật khẩu ⇒ tra <c>users</c> ⇒ phải <c>role = admin</c>,
    /// <c>status = active</c>. Sai bất kỳ bước nào ⇒ <c>null</c> (không nói rõ lý do để tránh dò tài khoản).
    /// </summary>
    Task<AuthUserDto?> LoginAdminAsync(string email, string password, CancellationToken ct = default);
}
