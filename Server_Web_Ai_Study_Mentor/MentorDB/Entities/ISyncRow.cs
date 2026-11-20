namespace Server_Web_Ai_Study_Mentor.MentorDB.Entities;

/// <summary>
/// 5 cột đồng bộ của bảng đồng bộ (11_Dong_Bo_Du_Lieu.md, Mục 2.2, 2.4; 10_Co_So_Du_Lieu.md, Mục 2 — "+5").
/// Cấu hình bằng <see cref="SyncRowModelBuilderExtensions.ConfigureSyncColumns{T}"/>.
/// </summary>
public interface ISyncRow
{
    /// <summary>UUID app sinh lúc tạo (server sinh cho thông báo), không đổi.</summary>
    Guid Uid { get; set; }

    /// <summary>Phiên bản bản ghi; server chỉ ghi khi bản gửi lên lớn hơn.</summary>
    long RowVersion { get; set; }

    /// <summary>Gán bằng trigger <c>Scripts/03_sync_seq.sql</c> mỗi lần INSERT / UPDATE — code C# không tự gán.</summary>
    long SyncSeq { get; set; }

    /// <summary>Xóa mềm (D5).</summary>
    bool IsDeleted { get; set; }

    /// <summary>Thời điểm xóa mềm; <c>SyncPurgeJob</c> xóa thật sau 30 ngày. Không có trong DTO.</summary>
    DateTime? DeletedAt { get; set; }
}
