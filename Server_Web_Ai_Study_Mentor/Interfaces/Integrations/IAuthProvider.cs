namespace Server_Web_Ai_Study_Mentor.Interfaces.Integrations;

/// <summary>Kiểm tra email / mật khẩu với Supabase Auth (05 Mục 8 — Admin đăng nhập). Chỉ Service gọi (luật L3).</summary>
public interface IAuthProvider
{
    /// <summary>Đúng email + mật khẩu ⇒ id tài khoản Supabase Auth (= <c>users.auth_user_id</c>); sai ⇒ <c>null</c>.</summary>
    Task<Guid?> SignInWithPasswordAsync(string email, string password, CancellationToken ct = default);
}
