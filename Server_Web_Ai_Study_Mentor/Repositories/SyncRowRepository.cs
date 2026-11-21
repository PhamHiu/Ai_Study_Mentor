using System.Linq.Expressions;
using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Repositories;

public class SyncRowRepository<T>(MentorDbContext db) : ISyncRowRepository<T> where T : class, ISyncRow
{
    public Task<T?> GetByUidAsync(Guid uid, CancellationToken ct = default) =>
        db.Set<T>().FirstOrDefaultAsync(x => x.Uid == uid, ct);

    public void Add(T row) => db.Set<T>().Add(row);

    public Task TouchAsync(Guid uid, CancellationToken ct = default) =>
        db.Set<T>().Where(x => x.Uid == uid)
            .ExecuteUpdateAsync(s => s.SetProperty(x => x.RowVersion, x => x.RowVersion), ct);

    public void SoftDelete(T row, long rowVersion)
    {
        row.IsDeleted = true;
        row.DeletedAt = DateTime.UtcNow;
        row.RowVersion = Math.Max(row.RowVersion, rowVersion);
    }

    public Task<List<T>> GetPageAsync(Expression<Func<T, bool>> ofUser, long after, int take, CancellationToken ct = default) =>
        db.Set<T>().AsNoTracking().Where(ofUser).Where(x => x.SyncSeq > after)
            .OrderBy(x => x.SyncSeq).Take(take).ToListAsync(ct);
}
