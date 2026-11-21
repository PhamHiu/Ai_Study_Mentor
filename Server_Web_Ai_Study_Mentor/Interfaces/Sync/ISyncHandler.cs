using Server_Web_Ai_Study_Mentor.DTOs.Sync;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Sync;

/// <summary>
/// 1 lớp / 1 loại dữ liệu đồng bộ (11 Mục 2.7). Thêm loại mới = thêm 1 handler + 1 dòng DI, không sửa <c>SyncService</c>.
/// <c>PullAsync</c> thêm ở S5.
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
}
