using Server_Web_Ai_Study_Mentor.DTOs.Account;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;

namespace Server_Web_Ai_Study_Mentor.Services;

public class AuthService(IUserRepository users) : IAuthService
{
    public async Task<AuthUserDto?> FindByAuthUserIdAsync(Guid authUserId, CancellationToken ct = default)
    {
        var u = await users.GetByAuthUserIdAsync(authUserId, ct);
        return u is null ? null : new AuthUserDto(u.UserId, u.Role, u.Status);
    }
}
