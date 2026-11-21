using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Services.Sync;

/// <summary>
/// Phần dùng chung của bảng quy tắc S4.3 cho mọi handler. Lỗi ⇒ ném <see cref="AppException"/>,
/// <c>SyncService</c> đổi sang <c>REJECTED</c> (FORBIDDEN, VALIDATION_ERROR) hoặc <c>RETRY</c> (PARENT_MISSING).
/// </summary>
public static class SyncRules
{
    /// <summary>Bản ghi / cha thuộc user khác (11 Mục 3.8).</summary>
    public static AppException Forbidden() =>
        new(StatusCodes.Status403Forbidden, AppConstants.ErrorCodes.Forbidden, "Bản ghi của người khác");

    /// <summary>Cha chưa có trên server (11 Mục 3.5) ⇒ app gửi lại lượt sau.</summary>
    public static AppException ParentMissing() =>
        new(StatusCodes.Status409Conflict, AppConstants.ErrorCodes.ParentMissing, "Chưa có bản ghi cha");

    public static SyncChangeResultDto Result(SyncChangeDto change, string status) => new(change.Entity, change.Uid, status);

    /// <summary>1 mục pull: dòng đã xóa ⇒ <c>Deleted = true</c>, <c>Data = {}</c> (không dựng DTO — 11 Mục 3.7).</summary>
    public static SyncItemDto Item(ISyncRow row, Func<object> data) =>
        new(row.Uid.ToString(), row.RowVersion, row.SyncSeq, row.IsDeleted ? new { } : data(), row.IsDeleted);
}
