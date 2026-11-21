using System.Linq.Expressions;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Repositories;

/// <summary>Thao tác chung trên 1 bảng đồng bộ (có 5 cột <see cref="ISyncRow"/>) — dùng trong <c>*SyncHandler.ApplyAsync</c>.</summary>
public interface ISyncRowRepository<T> where T : class, ISyncRow
{
    /// <summary>Tìm theo <c>uid</c> (có theo dõi thay đổi). <b>Không</b> lọc user — handler tự kiểm để trả <c>FORBIDDEN</c>.</summary>
    Task<T?> GetByUidAsync(Guid uid, CancellationToken ct = default);

    void Add(T row);

    /// <summary>
    /// "Chạm" bản ghi (D1, 11 Mục 3.1): <c>UPDATE … SET row_version = row_version</c> ⇒ trigger cấp <c>sync_seq</c> mới
    /// ⇒ máy gửi sẽ pull lại bản server. Chạy ngay (không cần <c>SaveChanges</c>).
    /// </summary>
    Task TouchAsync(Guid uid, CancellationToken ct = default);

    /// <summary>Xóa mềm (D5, 11 Mục 3.7): <c>is_deleted</c>, <c>deleted_at = now</c>, <c>row_version = max(đang lưu, gửi)</c>. Cần <c>SaveChanges</c>.</summary>
    void SoftDelete(T row, long rowVersion);

    /// <summary>
    /// Pull (11 Mục 2.6): tối đa <paramref name="take"/> dòng của user (<paramref name="ofUser"/> — L6) có <c>sync_seq &gt; after</c>,
    /// tăng dần, gồm cả dòng đã xóa. Chỉ đọc.
    /// </summary>
    Task<List<T>> GetPageAsync(Expression<Func<T, bool>> ofUser, long after, int take, CancellationToken ct = default);
}
