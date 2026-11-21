namespace Server_Web_Ai_Study_Mentor.Interfaces.Repositories;

/// <summary>Thống kê đồng bộ của 1 user (05 Mục 5.7, 11 Mục 3.10).</summary>
public interface ISyncStatsRepository
{
    /// <summary>
    /// <c>MAX(sync_seq)</c> từng loại đồng bộ của user (tính cả dòng đã xóa — tombstone vẫn phải pull).
    /// Đủ 10 khóa theo <c>SyncEntity.Order</c>; loại chưa có dữ liệu ⇒ 0.
    /// </summary>
    Task<Dictionary<string, long>> GetLatestSeqAsync(long userId, CancellationToken ct = default);
}
