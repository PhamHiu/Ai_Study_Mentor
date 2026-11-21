using Server_Web_Ai_Study_Mentor.DTOs.Sync;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Sync;

/// <summary>
/// 1 lớp / 1 loại dữ liệu đồng bộ (11 Mục 2.7). Thêm loại mới = thêm 1 handler + 1 dòng DI, không sửa <c>SyncService</c>.
/// </summary>
public interface ISyncHandler
{
    /// <summary>Giá trị <c>entity</c> trong push / pull (<c>AppConstants.SyncEntity</c>).</summary>
    string Entity { get; }

    /// <summary>
    /// Áp 1 mục push (đã nằm trong <c>ExecuteForUserAsync</c>): tự gọi <c>SaveChangesAsync</c>.
    /// Lỗi dữ liệu ⇒ trả <c>REJECTED</c> / <c>RETRY</c> hoặc ném <c>AppException</c>.
    /// </summary>
    Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct = default);

    /// <summary>
    /// Trả bản ghi của user có <c>sync_seq &gt; after</c>, tăng dần, <b>gồm cả bản đã xóa</b> (<c>Deleted</c>, <c>Data = {}</c>).
    /// Quét <c>limit + 1</c> dòng rồi mới lọc (<see cref="Services.Sync.SyncPage{T}"/>) ⇒ <c>NextAfter</c> vượt qua cả dòng bị lọc.
    /// Chỉ đọc (11 Mục 2.6).
    /// </summary>
    Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct = default);
}
