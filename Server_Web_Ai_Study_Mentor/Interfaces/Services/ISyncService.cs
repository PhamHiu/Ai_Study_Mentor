using Server_Web_Ai_Study_Mentor.DTOs.Sync;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Services;

public interface ISyncService
{
    /// <summary>
    /// <c>POST /sync/push</c> (11 Mục 2.6): khung sai ⇒ <c>AppException(400, VALIDATION_ERROR)</c>; còn lại xử lý từng mục
    /// theo thứ tự gửi, mỗi mục 1 transaction — lỗi 1 mục không chặn mục sau. Luôn ghi 1 dòng <c>sync_logs</c>.
    /// </summary>
    Task<SyncPushResultDto> PushAsync(long userId, SyncPushRequestDto request, CancellationToken ct = default);

    /// <summary>
    /// <c>GET /sync/pull</c> (11 Mục 2.6): <c>entity</c> sai / <c>after &lt; 0</c> ⇒ <c>AppException(400, VALIDATION_ERROR)</c>;
    /// <c>limit</c> mặc định và tối đa <c>Sync.PullLimit</c> (200). Chỉ đọc.
    /// </summary>
    Task<SyncPullResponseDto> PullAsync(long userId, string? entity, long after, int? limit, CancellationToken ct = default);
}
