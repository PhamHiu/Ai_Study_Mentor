using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.DTOs.Admin;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class UserRepository(MentorDbContext db) : IUserRepository
{
    public async Task<(IReadOnlyList<UserListItemDto> Items, int Total)> SearchAsync(
        string? search, string? status, string? educationLevel, string sort,
        int skip, int take, DateTime todayStartUtc, CancellationToken ct = default)
    {
        var q = db.Users.AsNoTracking().Where(u => u.Role == AppConstants.Roles.Student);

        if (!string.IsNullOrWhiteSpace(status)) q = q.Where(u => u.Status == status);
        if (!string.IsNullOrWhiteSpace(educationLevel)) q = q.Where(u => u.EducationLevel == educationLevel);
        if (!string.IsNullOrWhiteSpace(search))
        {
            var like = $"%{search.Trim()}%";
            long.TryParse(search.Trim(), out var idTerm); // tìm cả theo ID
            q = q.Where(u => u.UserId == idTerm
                || (u.Email != null && EF.Functions.ILike(u.Email, like))
                || (u.DisplayName != null && EF.Functions.ILike(u.DisplayName, like)));
        }

        var total = await q.CountAsync(ct);

        q = sort switch
        {
            "xp" => q.OrderByDescending(u => u.TotalXp).ThenByDescending(u => u.UserId),
            "registered" => q.OrderByDescending(u => u.CreatedAt).ThenByDescending(u => u.UserId),
            _ => q.OrderByDescending(u => u.UpdatedAt).ThenByDescending(u => u.UserId),
        };

        var items = await q.Skip(skip).Take(take).Select(u => new UserListItemDto(
            u.UserId, u.Email, u.DisplayName, u.EducationLevel, u.Level, u.TotalXp,
            db.AiUsageLogs.Count(a => a.UserId == u.UserId && a.Feature == AppConstants.AiFeature.Chat
                && !a.IsDeleted && a.CreatedAt >= todayStartUtc),
            u.UpdatedAt, u.Status)).ToListAsync(ct);

        return (items, total);
    }

    public Task<UserDetailDto?> GetDetailAsync(long userId, CancellationToken ct = default) =>
        db.Users.AsNoTracking().Where(u => u.UserId == userId).Select(u => new UserDetailDto(
            u.UserId, u.AuthUserId, u.Email, u.DisplayName, u.EducationLevel, u.Subjects, u.ExplanationStyle,
            u.Level, u.TotalXp, u.CurrentStreak, u.LongestStreak, u.FcmToken != null && u.FcmToken != "", u.Status,
            u.CreatedAt, u.UpdatedAt,
            db.Conversations.Count(c => c.UserId == u.UserId && !c.IsDeleted),
            db.AiUsageLogs.Count(a => a.UserId == u.UserId && a.Feature == AppConstants.AiFeature.Chat && !a.IsDeleted),
            db.QuizAttempts.Count(qa => qa.UserId == u.UserId && qa.Status == AppConstants.AttemptStatus.Done && !qa.IsDeleted),
            db.QuizAttempts.Where(qa => qa.UserId == u.UserId && qa.Status == AppConstants.AttemptStatus.Done
                    && !qa.IsDeleted && qa.Score != null)
                .Average(qa => (double?)qa.Score)))
            .FirstOrDefaultAsync(ct);

    public Task<int> SetStatusAsync(long userId, string status, CancellationToken ct = default) =>
        db.Users.Where(u => u.UserId == userId && u.Role == AppConstants.Roles.Student)
            .ExecuteUpdateAsync(s => s
                .SetProperty(u => u.Status, status)
                .SetProperty(u => u.UpdatedAt, DateTime.UtcNow), ct);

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
