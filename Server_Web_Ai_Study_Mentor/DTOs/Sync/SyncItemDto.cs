namespace Server_Web_Ai_Study_Mentor.DTOs.Sync;

/// <summary>
/// 1 mục của <c>GET /sync/pull</c>. <c>Data</c> = DTO bản ghi (kiểu thật, ghi theo kiểu lúc chạy);
/// dòng đã xóa ⇒ <c>Deleted = true</c>, <c>Data = new { }</c>. <c>Seq</c> = <c>sync_seq</c> của dòng.
/// </summary>
public record SyncItemDto(string Uid, long RowVersion, long Seq, object Data, bool Deleted = false);
