using System.Diagnostics;
using System.Text.Json;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services.Sync;

/// <summary>Nhận backup (11 Mục 2.6; kế hoạch S4.2). Logic từng loại dữ liệu nằm ở <see cref="ISyncHandler"/>.</summary>
public class SyncService(
    IEnumerable<ISyncHandler> handlers,
    IUnitOfWork unitOfWork,
    ISyncLogRepository syncLogs,
    ILogger<SyncService> logger) : ISyncService
{
    private readonly Dictionary<string, ISyncHandler> _handlers = handlers.ToDictionary(h => h.Entity);
    private static readonly JsonSerializerOptions LogJson = new(JsonSerializerDefaults.Web);

    public async Task<SyncPushResultDto> PushAsync(long userId, SyncPushRequestDto request, CancellationToken ct = default)
    {
        var watch = Stopwatch.StartNew();
        var changes = request.Changes;
        if (FrameError(changes) is { } error)
        {
            await WriteLogAsync(userId, changes?.Count ?? 0, [], StatusCodes.Status400BadRequest, watch, ct);
            throw new AppException(StatusCodes.Status400BadRequest, ErrorCodes.Validation, error);
        }

        var results = new List<SyncChangeResultDto>(changes!.Count);
        foreach (var change in changes)
            results.Add(await ApplyOneAsync(userId, change, ct));

        await WriteLogAsync(userId, changes.Count, results, StatusCodes.Status200OK, watch, ct);
        return new SyncPushResultDto(results);
    }

    public Task<SyncPullResponseDto> PullAsync(long userId, string? entity, long after, int? limit, CancellationToken ct = default)
    {
        if (entity is null || !_handlers.TryGetValue(entity, out var handler))
            throw new AppException(StatusCodes.Status400BadRequest, ErrorCodes.Validation, $"entity không hợp lệ: {entity}");
        if (after < 0)
            throw new AppException(StatusCodes.Status400BadRequest, ErrorCodes.Validation, "after phải ≥ 0");
        var take = Math.Clamp(limit ?? AppConstants.Sync.PullLimit, 1, AppConstants.Sync.PullLimit);
        return handler.PullAsync(userId, after, take, ct);
    }

    private string? FrameError(List<SyncChangeDto>? changes)
    {
        if (changes is null || changes.Count == 0) return "Thiếu changes";
        if (changes.Count > AppConstants.Sync.PushBatch) return $"Tối đa {AppConstants.Sync.PushBatch} mục / lần";
        if (changes.FirstOrDefault(c => !_handlers.ContainsKey(c.Entity)) is { } bad) return $"entity không hợp lệ: {bad.Entity}";
        if (changes.Any(c => !Guid.TryParse(c.Uid, out _))) return "uid phải là GUID";
        return null;
    }

    /// <summary>Mỗi mục 1 transaction; lỗi chỉ ảnh hưởng mục đó (rollback + bỏ thay đổi dở).</summary>
    private async Task<SyncChangeResultDto> ApplyOneAsync(long userId, SyncChangeDto change, CancellationToken ct)
    {
        try
        {
            return await unitOfWork.ExecuteForUserAsync(userId, () => _handlers[change.Entity].ApplyAsync(userId, change, ct), ct);
        }
        catch (AppException ex)
        {
            unitOfWork.ClearChanges();
            // PARENT_MISSING là lỗi tạm (cha tới sau) ⇒ app gửi lại; còn lại là lỗi dữ liệu ⇒ app dừng gửi
            var status = ex.ErrorCode == ErrorCodes.ParentMissing ? PushStatus.Retry : PushStatus.Rejected;
            return new SyncChangeResultDto(change.Entity, change.Uid, status, ex.ErrorCode);
        }
        catch (Exception ex) when (ex is not OperationCanceledException)
        {
            unitOfWork.ClearChanges();
            logger.LogError(ex, "Push lỗi: user {UserId}, {Entity} {Uid}", userId, change.Entity, change.Uid);
            return new SyncChangeResultDto(change.Entity, change.Uid, PushStatus.Retry, ErrorCodes.Server);
        }
    }

    /// <summary>1 dòng <c>sync_logs</c> / request (kể cả 400). Ghi lỗi ⇒ chỉ <c>ILogger</c>, vẫn trả kết quả.</summary>
    private async Task WriteLogAsync(long userId, int itemCount, List<SyncChangeResultDto> results, int httpStatus, Stopwatch watch, CancellationToken ct)
    {
        try
        {
            unitOfWork.ClearChanges();
            var errors = results.Where(r => r.Status is PushStatus.Retry or PushStatus.Rejected)
                .Select(r => new { r.Entity, r.Uid, r.Status, r.ErrorCode }).ToList();
            syncLogs.Add(new SyncLog
            {
                UserId = userId,
                ItemCount = itemCount,
                AppliedCount = results.Count(r => r.Status == PushStatus.Applied),
                IgnoredCount = results.Count(r => r.Status == PushStatus.Ignored),
                RetryCount = results.Count(r => r.Status == PushStatus.Retry),
                RejectedCount = results.Count(r => r.Status == PushStatus.Rejected),
                Errors = errors.Count == 0 ? null : JsonSerializer.Serialize(errors, LogJson),
                HttpStatus = httpStatus,
                DurationMs = (int)watch.ElapsedMilliseconds,
            });
            await unitOfWork.SaveChangesAsync(ct);
        }
        catch (Exception ex) when (ex is not OperationCanceledException)
        {
            unitOfWork.ClearChanges();
            logger.LogError(ex, "Ghi sync_logs lỗi: user {UserId}", userId);
        }
    }
}
