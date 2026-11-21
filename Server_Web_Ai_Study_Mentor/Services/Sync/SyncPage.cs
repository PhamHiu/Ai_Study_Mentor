using Server_Web_Ai_Study_Mentor.DTOs.Sync;

namespace Server_Web_Ai_Study_Mentor.Services.Sync;

/// <summary>
/// 1 trang pull (11 Mục 2.6): repository quét <c>limit + 1</c> dòng theo <c>sync_seq</c> ⇒ giữ <c>limit</c> dòng đầu,
/// <c>HasMore</c> = có dòng thứ <c>limit + 1</c>.
/// Lọc (vd thông báo chưa gửi, ai_usage cũ) làm <b>sau</b> khi quét ⇒ <c>NextAfter</c> = seq dòng cuối <b>đã quét</b>,
/// nên con trỏ app vẫn đuổi kịp <c>latestSeq</c> của <c>/config</c> (11 Mục 3.10 — không pull rỗng mãi).
/// </summary>
public sealed record SyncPage<T>(List<T> Rows, bool HasMore)
{
    public static SyncPage<T> From(List<T> scanned, int limit) => new(scanned.Take(limit).ToList(), scanned.Count > limit);

    /// <param name="items">Dựng mục trả về từ <see cref="Rows"/> (lọc + map) — 1 lần cho cả trang để đọc bảng con theo lô.</param>
    public SyncPullResponseDto ToResponse(long after, Func<T, long> seq, Func<List<T>, IEnumerable<SyncItemDto>> items) =>
        new(items(Rows).ToList(), Rows.Count == 0 ? after : seq(Rows[^1]), HasMore);
}
