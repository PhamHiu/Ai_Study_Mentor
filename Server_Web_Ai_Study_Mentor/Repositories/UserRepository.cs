using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class UserRepository(MentorDbContext db) : IUserRepository
{
    public Task<User?> GetByAuthUserIdAsync(Guid authUserId, CancellationToken ct = default) =>
        db.Users.AsNoTracking().FirstOrDefaultAsync(u => u.AuthUserId == authUserId, ct);

    public Task<User?> GetByIdAsync(long userId, CancellationToken ct = default) =>
        db.Users.FirstOrDefaultAsync(u => u.UserId == userId, ct);
}
