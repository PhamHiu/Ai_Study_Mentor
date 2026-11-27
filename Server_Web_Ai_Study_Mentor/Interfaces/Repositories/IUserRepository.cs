using Server_Web_Ai_Study_Mentor.DTOs.Admin;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Repositories;

public interface IUserRepository
{
    /// <summary>ADM02.01/02: danh sách học sinh theo tìm kiếm + lọc + sắp xếp, 1 trang. Trả kèm tổng số khớp. Chỉ đọc.</summary>
    Task<(IReadOnlyList<UserListItemDto> Items, int Total)> SearchAsync(
        string? search, string? status, string? educationLevel, string sort,
        int skip, int take, DateTime todayStartUtc, CancellationToken ct = default);

    /// <summary>ADM02.03/05: chi tiết 1 học sinh + thống kê hoạt động; không có ⇒ <c>null</c>. Chỉ đọc.</summary>
    Task<UserDetailDto?> GetDetailAsync(long userId, CancellationToken ct = default);

    /// <summary>ADM02.04: đổi <c>status</c> (khóa/mở) — chỉ áp cho tài khoản <c>student</c>. Trả số dòng đổi (0 = không có / là admin).</summary>
    Task<int> SetStatusAsync(long userId, string status, CancellationToken ct = default);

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
