using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services.Sync.Handlers;

/// <summary>
/// <c>feedback</c> — bảng chỉ thêm (11 Mục 3.6): app tạo, Admin trả lời (<c>status</c>, <c>admin_note</c> do Admin — không nhận từ app).
/// Quy tắc chung: kế hoạch S4.3.
/// </summary>
public class FeedbackSyncHandler(ISyncRowRepository<Feedback> feedback, IUnitOfWork unitOfWork) : ISyncHandler
{
    public const int ContentMaxLength = 2000;

    public string Entity => SyncEntity.Feedback;

    public async Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct = default)
    {
        var uid = Guid.Parse(change.Uid); // SyncService đã kiểm GUID
        var row = await feedback.GetByUidAsync(uid, ct);
        if (row != null && row.UserId != userId) throw SyncRules.Forbidden();

        if (change.Deleted)
        {
            if (row == null || row.IsDeleted) return SyncRules.Result(change, PushStatus.Ignored);
            feedback.SoftDelete(row, change.RowVersion);
            await unitOfWork.SaveChangesAsync(ct);
            return SyncRules.Result(change, PushStatus.Applied);
        }

        var dto = SyncData.Parse<FeedbackDto>(change.Data);
        var category = SyncData.OneOf(dto.Category, "category", FeedbackCategory.All);
        var content = SyncData.Text(dto.Content, "content", ContentMaxLength);
        var createdAt = SyncData.Time(dto.CreatedAt, "createdAt");

        if (row != null)
        {
            // Đã có (gửi lại / bản đã xóa): app không sửa được feedback ⇒ IGNORED + chạm (D1, D5)
            await feedback.TouchAsync(uid, ct);
            return SyncRules.Result(change, PushStatus.Ignored);
        }

        feedback.Add(new Feedback
        {
            Uid = uid,
            UserId = userId,
            RowVersion = change.RowVersion,
            Category = category,
            Content = content,
            Status = FeedbackStatus.New,
            CreatedAt = createdAt,
            UpdatedAt = DateTime.UtcNow,
        });
        await unitOfWork.SaveChangesAsync(ct);
        return SyncRules.Result(change, PushStatus.Applied);
    }

    /// <summary>Trả cả <c>status</c>, <c>adminNote</c> do Admin ghi.</summary>
    public async Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct = default) =>
        SyncPage<Feedback>.From(await feedback.GetPageAsync(f => f.UserId == userId, after, limit + 1, ct), limit)
            .ToResponse(after, f => f.SyncSeq, rows => rows.Select(f => SyncRules.Item(f, () =>
                new FeedbackDto(f.Category, f.Content, SyncTime.Format(f.CreatedAt), f.Status, f.AdminNote))));
}
