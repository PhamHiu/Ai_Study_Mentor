using System.Text.Json;
using Microsoft.Extensions.Logging.Abstractions;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Repositories;
using Server_Web_Ai_Study_Mentor.Services.Sync;
using Server_Web_Ai_Study_Mentor.Services.Sync.Handlers;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;

namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>
/// Hạ tầng test push (S4). <c>UnitOfWork.ExecuteForUserAsync</c> tự mở transaction ⇒ KHÔNG chạy được trong
/// <see cref="SeededDbExtensions.ExecInRollbackAsync"/>. Thay vào đó:
/// mỗi lớp test 1 DB tạm riêng (<c>IClassFixture&lt;SeededDbFixture&gt;</c>), mỗi test 1 user mới (cô lập theo
/// <c>user_id</c> — L6), mỗi thao tác 1 <see cref="MentorDbContext"/> mới (giống 1 request), dữ liệu commit thật.
/// </summary>
internal sealed class SyncTestKit(PostgresDatabase db)
{
    public MentorDbContext NewContext() => ModelFactory.CreateContext(db.ConnectionString);

    /// <summary>Tạo 1 tài khoản (auth.users ⇒ trigger 01 ⇒ users) ⇒ (<c>user_id</c>, <c>auth_user_id</c>).</summary>
    public async Task<(long UserId, Guid AuthUid)> CreateUserAsync()
    {
        await using var c = await db.OpenConnectionAsync();
        var userId = await UserAsync(c);
        var authUid = (Guid)(await ScalarAsync(c, $"SELECT auth_user_id FROM users WHERE user_id = {userId}"))!;
        return (userId, authUid);
    }

    /// <summary>1 request push như thật: context mới + <see cref="SyncService"/> với các handler thật đã làm.</summary>
    public async Task<SyncPushResultDto> PushAsync(long userId, params SyncChangeDto[] changes)
    {
        await using var ctx = NewContext();
        var uow = new UnitOfWork(ctx);
        var service = new SyncService(Handlers(ctx, uow), uow, new SyncLogRepository(ctx), NullLogger<SyncService>.Instance);
        return await service.PushAsync(userId, new SyncPushRequestDto([.. changes]));
    }

    /// <summary>1 request pull như thật (context mới). <paramref name="limit"/> null ⇒ mặc định 200.</summary>
    public async Task<SyncPullResponseDto> PullAsync(long userId, string entity, long after = 0, int? limit = null)
    {
        await using var ctx = NewContext();
        var uow = new UnitOfWork(ctx);
        var service = new SyncService(Handlers(ctx, uow), uow, new SyncLogRepository(ctx), NullLogger<SyncService>.Instance);
        return await service.PullAsync(userId, entity, after, limit);
    }

    /// <summary>Pull hết các trang như <c>SyncWorker</c> (gọi tới khi <c>hasMore = false</c>) ⇒ (mọi mục, con trỏ cuối, số trang).</summary>
    public async Task<(List<SyncItemDto> Items, long Cursor, int Pages)> PullAllAsync(long userId, string entity, long after = 0, int? limit = null)
    {
        var items = new List<SyncItemDto>();
        var pages = 0;
        while (true)
        {
            var page = await PullAsync(userId, entity, after, limit);
            pages++;
            items.AddRange(page.Items);
            after = page.NextAfter;
            if (!page.HasMore) return (items, after, pages);
        }
    }

    /// <summary>Đọc <c>data</c> của 1 mục pull như app (JSON Web camelCase ⇒ DTO record).</summary>
    public static T Data<T>(SyncItemDto item) =>
        JsonSerializer.SerializeToElement(item.Data, TestJson.Options).Deserialize<T>(TestJson.Options)!;

    /// <summary>Đăng ký handler giống <c>Program.cs</c> — thêm dần theo module S4.</summary>
    private static IEnumerable<ISyncHandler> Handlers(MentorDbContext ctx, IUnitOfWork uow) =>
    [
        new ConversationSyncHandler(new SyncRowRepository<Conversation>(ctx), new ConversationRepository(ctx), uow),
        new MessageSyncHandler(new SyncRowRepository<Message>(ctx), new SyncRowRepository<Conversation>(ctx),
            new ConversationRepository(ctx), new UserRepository(ctx), uow),
        new GameSyncHandler(new SyncRowRepository<Game>(ctx), new SyncRowRepository<Conversation>(ctx), new GameRepository(ctx), uow),
        new AttemptSyncHandler(new SyncRowRepository<QuizAttempt>(ctx), new GameRepository(ctx), uow),
        new XpSyncHandler(new SyncRowRepository<XpLedger>(ctx), new SettingRepository(ctx), new UserRepository(ctx), uow),
        new AiUsageSyncHandler(new SyncRowRepository<AiUsageLog>(ctx), new SettingRepository(ctx), uow),
        new ProfileSyncHandler(new UserRepository(ctx), uow),
        new UserRewardSyncHandler(new SyncRowRepository<UserLevelReward>(ctx), new UserRewardRepository(ctx), new SettingRepository(ctx), uow),
        new NotificationSyncHandler(new SyncRowRepository<Notification>(ctx), uow),
        new FeedbackSyncHandler(new SyncRowRepository<Feedback>(ctx), uow),
    ];

    /// <summary>1 mục push như app gửi: <paramref name="data"/> ghi camelCase (J5); chỉ đưa field cần gửi (J1, J2).</summary>
    public static SyncChangeDto Change(string entity, Guid uid, long rowVersion, object data) =>
        new(entity, uid.ToString(), rowVersion, JsonSerializer.SerializeToElement(data, TestJson.Options));

    /// <summary>Mục xóa (tombstone): <c>deleted = true</c>, <c>data = {}</c>.</summary>
    public static SyncChangeDto Delete(string entity, Guid uid, long rowVersion) =>
        new(entity, uid.ToString(), rowVersion, JsonSerializer.SerializeToElement(new { }), Deleted: true);
}
