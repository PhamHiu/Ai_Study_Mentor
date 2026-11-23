using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.Helpers;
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

    public Task RecalculateTotalXpAsync(long userId, CancellationToken ct = default) =>
        db.Users.Where(u => u.UserId == userId)
            .ExecuteUpdateAsync(s => s.SetProperty(u => u.TotalXp,
                u => db.XpLedger.Where(x => x.UserId == userId && !x.IsDeleted).Sum(x => (long)x.XpAmount)), ct);

    public Task<List<long>> GetActiveStudentIdsAsync(CancellationToken ct = default) =>
        db.Users.AsNoTracking()
            .Where(u => u.Role == AppConstants.Roles.Student && u.Status == AppConstants.UserStatus.Active)
            .OrderBy(u => u.UserId).Select(u => u.UserId).ToListAsync(ct);

    public Task TouchAsync(long userId, CancellationToken ct = default) =>
        db.Users.Where(u => u.UserId == userId)
            .ExecuteUpdateAsync(s => s.SetProperty(u => u.RowVersion, u => u.RowVersion), ct);
}
