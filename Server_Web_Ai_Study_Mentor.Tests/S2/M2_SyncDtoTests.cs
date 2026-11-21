using System.Text.Json;
using System.Text.Json.Nodes;
using Server_Web_Ai_Study_Mentor.DTOs.Sync;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

namespace Server_Web_Ai_Study_Mentor.Tests.S2;

/// <summary>
/// S2-M2 — 6 DTO khung đồng bộ (11, Mục 2.6). JSON đầu vào viết ĐÚNG như app gửi:
/// app bỏ field bằng giá trị mặc định và field null (J1, J2).
/// </summary>
[Trait("Module", "S2-M2")]
[Trait("Task", "S2-M2-T1")]
public class M2_SyncDtoTests
{
    /// <summary>Bản ghi mẫu dùng làm <c>data</c> khi pull — để kiểm <c>data</c> ghi theo kiểu thật.</summary>
    private record MauDto(string ConversationUid, bool Bookmark, string? ImageUrl);

    [Fact]
    public void PushRequest_DocJsonApp()
    {
        const string json = """
            {"changes":[{"entity":"message","uid":"9a77","rowVersion":2,
                         "data":{"conversationUid":"4f1c","content":"Xin chào","bookmark":true}}]}
            """;

        var req = TestJson.Deserialize<SyncPushRequestDto>(json);

        var c = Assert.Single(req.Changes!);
        Assert.Equal("message", c.Entity);
        Assert.Equal("9a77", c.Uid);
        Assert.Equal(2, c.RowVersion);
        Assert.False(c.Deleted); // app không gửi deleted=false
        Assert.Equal(JsonValueKind.Object, c.Data.ValueKind);
        Assert.Equal("4f1c", c.Data.GetProperty("conversationUid").GetString());
        Assert.True(c.Data.GetProperty("bookmark").GetBoolean());
    }

    [Fact]
    public void PushRequest_Tombstone()
    {
        const string json = """{"changes":[{"entity":"conversation","uid":"4f1c","rowVersion":3,"deleted":true,"data":{}}]}""";

        var c = Assert.Single(TestJson.Deserialize<SyncPushRequestDto>(json).Changes!);

        Assert.True(c.Deleted);
        Assert.Empty(c.Data.EnumerateObject());
    }

    [Fact]
    public void PushRequest_ThieuChanges_LaNull()
    {
        Assert.Null(TestJson.Deserialize<SyncPushRequestDto>("{}").Changes);
    }

    [Fact]
    public void PushResult_GhiJson_DungTen()
    {
        var result = new SyncPushResultDto(
        [
            new SyncChangeResultDto("message", "9a77", "APPLIED"),
            new SyncChangeResultDto("message", "9a78", "RETRY", "PARENT_MISSING"),
        ]);

        var node = TestJson.SerializeToNode(result);

        var items = node["results"]!.AsArray();
        Assert.Equal(2, items.Count);
        Assert.Equal(["entity", "uid", "status", "errorCode"], items[0]!.AsObject().Select(p => p.Key));
        Assert.Equal("APPLIED", (string?)items[0]!["status"]);
        Assert.Null(items[0]!["errorCode"]);
        Assert.Equal("PARENT_MISSING", (string?)items[1]!["errorCode"]);
    }

    [Fact]
    public void PullResponse_GhiJson_DungTen()
    {
        var resp = new SyncPullResponseDto(
            [new SyncItemDto("9a77", 2, 1533, new MauDto("4f1c", true, null))],
            NextAfter: 1533, HasMore: false);

        var node = TestJson.SerializeToNode(resp);

        Assert.Equal(["items", "nextAfter", "hasMore"], node.AsObject().Select(p => p.Key));
        Assert.Equal(1533L, (long?)node["nextAfter"]);
        Assert.False((bool?)node["hasMore"]);

        var item = node["items"]![0]!.AsObject();
        Assert.Equal(["uid", "rowVersion", "seq", "data", "deleted"], item.Select(p => p.Key));
        Assert.False((bool?)item["deleted"]);
        Assert.Equal(1533L, (long?)item["seq"]);
        // data ghi theo kiểu thật của bản ghi (không phải object rỗng)
        var data = item["data"]!.AsObject();
        Assert.Equal("4f1c", (string?)data["conversationUid"]);
        Assert.True((bool?)data["bookmark"]);
    }

    [Fact]
    public void PullResponse_DongDaXoa_DataRong()
    {
        var item = new SyncItemDto("4f1c", 3, 1540, new { }, Deleted: true);

        var node = TestJson.SerializeToNode(item);

        Assert.True((bool?)node["deleted"]);
        Assert.Empty(node["data"]!.AsObject());
        Assert.Equal("{}", node["data"]!.ToJsonString());
    }
}
