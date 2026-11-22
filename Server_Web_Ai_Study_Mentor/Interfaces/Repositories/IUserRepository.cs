using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Repositories;

public interface IUserRepository
{
    /// <summary>Tra user theo <c>sub</c> của JWT Supabase (chỉ đọc, không theo dõi thay đổi).</summary>
    Task<User?> GetByAuthUserIdAsync(Guid authUserId, CancellationToken ct = default);

    /// <summary>Lấy user để sửa (có theo dõi thay đổi).</summary>
    Task<User?> GetByIdAsync(long userId, CancellationToken ct = default);

    /// <summary><c>total_xp = SUM(xp_ledger.xp_amount)</c> các dòng chưa xóa của user (11 Mục 2.6) — chạy ngay.</summary>
    Task RecalculateTotalXpAsync(long userId, CancellationToken ct = default);

    /// <summary><c>user_id</c> của mọi học sinh đang hoạt động (<c>role = student</c>, <c>status = active</c>) — người nhận thông báo (sơ đồ 07 bước 6).</summary>
    Task<List<long>> GetActiveStudentIdsAsync(CancellationToken ct = default);

    /// <summary>"Chạm" dòng users (D1): <c>row_version = row_version</c> ⇒ trigger cấp <c>sync_seq</c> mới cho <c>profile</c>.</summary>
    Task TouchAsync(long userId, CancellationToken ct = default);
}
