using Server_Web_Ai_Study_Mentor.DTOs.Account;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Integrations;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Services;

public class AuthService(IUserRepository users, IAuthProvider authProvider) : IAuthService
{
    public async Task<AuthUserDto?> FindByAuthUserIdAsync(Guid authUserId, CancellationToken ct = default)
    {
        var u = await users.GetByAuthUserIdAsync(authUserId, ct);
        return u is null ? null : new AuthUserDto(u.UserId, u.Role, u.Status);
    }

    public async Task<AuthUserDto?> LoginAdminAsync(string email, string password, CancellationToken ct = default)
    {
        var authUserId = await authProvider.SignInWithPasswordAsync(email.Trim(), password, ct);
        if (authUserId is null) return null;

        var user = await FindByAuthUserIdAsync(authUserId.Value, ct);
        return user is { Role: AppConstants.Roles.Admin, Status: AppConstants.UserStatus.Active } ? user : null;
    }
}
