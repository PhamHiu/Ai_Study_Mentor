using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class AiUsageRepository(MentorDbContext db) : IAiUsageRepository
{
    public Task<int> CountSuccessSinceAsync(long userId, IReadOnlyCollection<string> features, DateTime sinceUtc, CancellationToken ct = default) =>
        db.AiUsageLogs.AsNoTracking()
            .CountAsync(x => x.UserId == userId && !x.IsDeleted && x.Status == "success"
                && features.Contains(x.Feature) && x.CreatedAt >= sinceUtc, ct);
}
