using System.Text.Json;
using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S5;

/// <summary>S5-M3 — pull <c>conversation</c> (+ summary) + <c>message</c> (JOIN hội thoại, <c>conversationUid</c>) (11 Mục 2.6, 3.7).</summary>
[Trait("Module", "S5-M3")]
[Trait("Task", "S5-M3-T1")]
public class M3_ConversationMessagePullTests(SeededDbFixture fx) : IClassFixture<SeededDbFixture>
{
    private SyncTestKit Kit => new(fx.Db);

    private static string Now() => DateTime.UtcNow.ToString("O");

    private static SyncChangeDto Conversation(Guid uid, string? summary = null) =>
        SyncTestKit.Change(C.SyncEntity.Conversation, uid, 1,
            new { createdAt = Now(), updatedAt = Now(), title = "Toán", subject = "math", isFavorite = true, summary });

    private static SyncChangeDto Message(Guid uid, Guid conversationUid, string? requestId = null) =>
        SyncTestKit.Change(C.SyncEntity.Message, uid, 1,
            new { conversationUid = conversationUid.ToString(), sender = "ai", content = "Đáp án x = ±2", createdAt = Now(), bookmark = true, requestId });

    [Fact]
    public async Task Conversation_Pull_KemSummary_KhongCoThiNull()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var withSummary = Guid.NewGuid();
        var without = Guid.NewGuid();
        await Kit.PushAsync(u, Conversation(withSummary, "Đề bài: x² = 4"), Conversation(without));

        var items = (await Kit.PullAsync(u, C.SyncEntity.Conversation)).Items;

        Assert.Equal([withSummary.ToString(), without.ToString()], items.Select(i => i.Uid));
        var a = SyncTestKit.Data<ConversationDto>(items[0]);
        Assert.Equal(("Toán", "math", true, "Đề bài: x² = 4"), (a.Title, a.Subject, a.IsFavorite, a.Summary));
        Assert.Null(SyncTestKit.Data<ConversationDto>(items[1]).Summary);
    }

    [Fact]
    public async Task Message_Pull_CoConversationUid_DungField()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        var msg = Guid.NewGuid();
        var requestId = Guid.NewGuid().ToString();
        await Kit.PushAsync(u, Conversation(conv), Message(msg, conv, requestId));

        var item = Assert.Single((await Kit.PullAsync(u, C.SyncEntity.Message)).Items);

        Assert.Equal(msg.ToString(), item.Uid);
        var m = SyncTestKit.Data<MessageDto>(item);
        Assert.Equal((conv.ToString(), "ai", "Đáp án x = ±2", true, requestId, (string?)null),
            (m.ConversationUid, m.Sender, m.Content, m.Bookmark, m.RequestId, m.ImageUrl));
        Assert.EndsWith("Z", m.CreatedAt);
    }

    [Fact]
    public async Task HoiThoaiDaXoa_CaHoiThoaiVaTinNhanLaTombstone()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        var msg = Guid.NewGuid();
        await Kit.PushAsync(u, Conversation(conv, "tóm tắt"), Message(msg, conv));
        await Kit.PushAsync(u, SyncTestKit.Delete(C.SyncEntity.Conversation, conv, 2));

        var c = Assert.Single((await Kit.PullAsync(u, C.SyncEntity.Conversation)).Items);
        var m = Assert.Single((await Kit.PullAsync(u, C.SyncEntity.Message)).Items);

        Assert.True(c.Deleted && m.Deleted);
        Assert.Equal("{}", JsonSerializer.Serialize(c.Data));
        Assert.Equal("{}", JsonSerializer.Serialize(m.Data));
    }

    [Fact]
    public async Task KhongThayHoiThoaiVaTinNhanUserKhac()
    {
        var (a, _) = await Kit.CreateUserAsync();
        var (b, _) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        await Kit.PushAsync(a, Conversation(conv), Message(Guid.NewGuid(), conv));

        Assert.Empty((await Kit.PullAsync(b, C.SyncEntity.Conversation)).Items);
        Assert.Empty((await Kit.PullAsync(b, C.SyncEntity.Message)).Items); // L6 qua JOIN conversations
    }

    [Fact]
    public async Task Message_250Dong_Trang200VaTrang50_PullLaiRong()
    {
        var (u, _) = await Kit.CreateUserAsync();
        var conv = Guid.NewGuid();
        await Kit.PushAsync(u, Conversation(conv));
        var messages = Enumerable.Range(0, 250).Select(_ => Message(Guid.NewGuid(), conv)).ToList();
        foreach (var batch in messages.Chunk(C.Sync.PushBatch)) await Kit.PushAsync(u, batch);

        var first = await Kit.PullAsync(u, C.SyncEntity.Message);
        var second = await Kit.PullAsync(u, C.SyncEntity.Message, first.NextAfter);
        var third = await Kit.PullAsync(u, C.SyncEntity.Message, second.NextAfter);

        Assert.Equal((200, true), (first.Items.Count, first.HasMore));
        Assert.Equal((50, false), (second.Items.Count, second.HasMore));
        Assert.Equal((0, second.NextAfter), (third.Items.Count, third.NextAfter));
        Assert.Equal(250, first.Items.Concat(second.Items).Select(i => i.Uid).Distinct().Count());
    }
}
