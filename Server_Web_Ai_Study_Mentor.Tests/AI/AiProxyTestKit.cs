using Microsoft.AspNetCore.DataProtection;
using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.DTOs.Ai;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Integrations;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Repositories;
using Server_Web_Ai_Study_Mentor.Services.Ai;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;

namespace Server_Web_Ai_Study_Mentor.Tests.AI;

/// <summary>Client AI giả: mỗi lần gọi lấy 1 kịch bản theo thứ tự; ghi lại model đã gọi + khóa đã dùng.</summary>
internal sealed class FakeAiClient : IAiClient
{
    private readonly System.Collections.Concurrent.ConcurrentQueue<(string[] Deltas, AiCallResult Result)> _script = new();
    public readonly System.Collections.Concurrent.ConcurrentQueue<(string Model, string ApiKey, AiChatCall? Call, string? Prompt)> Calls = new();

    public FakeAiClient Ok(string text, int input = 10, int output = 20, params string[] deltas)
    {
        _script.Enqueue((deltas.Length > 0 ? deltas : [text], new AiCallResult(true, text, input, output, 200, null)));
        return this;
    }

    public FakeAiClient Fail(int? status, string error = "lỗi", params string[] deltasBeforeFail)
    {
        _script.Enqueue((deltasBeforeFail, new AiCallResult(false, "", 0, 0, status, error)));
        return this;
    }

    public async Task<AiCallResult> StreamChatAsync(AiTarget target, AiChatCall call, Func<string, Task> onDelta, CancellationToken ct)
    {
        Calls.Enqueue((target.Model, target.ApiKey, call, null));
        Assert.True(_script.TryDequeue(out var step));
        var (deltas, result) = step;
        foreach (var d in deltas) await onDelta(d);
        return result;
    }

    public Task<AiCallResult> GenerateImageAsync(AiTarget target, string prompt, CancellationToken ct)
    {
        Calls.Enqueue((target.Model, target.ApiKey, null, prompt));
        Assert.True(_script.TryDequeue(out var step));
        return Task.FromResult(step.Result);
    }
}

/// <summary>Bộ ghi SSE giả: ghi lại thứ tự sự kiện.</summary>
internal sealed class FakeStreamWriter : IAiStreamWriter
{
    public readonly List<string> Events = [];
    public readonly List<string> Deltas = [];
    public AiChatDoneDto? Done;
    public (string Code, string Message)? Error;

    public Task DeltaAsync(string text) { Events.Add("delta"); Deltas.Add(text); return Task.CompletedTask; }
    public Task RestartAsync() { Events.Add("restart"); return Task.CompletedTask; }
    public Task DoneAsync(AiChatDoneDto done) { Events.Add("done"); Done = done; return Task.CompletedTask; }
    public Task ErrorAsync(string code, string message) { Events.Add("error"); Error = (code, message); return Task.CompletedTask; }
}

internal sealed class MutableClock(DateTimeOffset now) : TimeProvider
{
    public DateTimeOffset Now { get; set; } = now;
    public override DateTimeOffset GetUtcNow() => Now;
}

/// <summary>Dựng <see cref="AiProxyService"/> như 1 request thật (context mới) trên DB seed; health + clock dùng chung giữa các request.</summary>
internal sealed class AiProxyTestKit
{
    private readonly PostgresDatabase db;
    public readonly AiKeyProtector Keys = new(new EphemeralDataProtectionProvider());
    public readonly MutableClock Clock = new(DateTimeOffset.UtcNow);
    public readonly AiProviderHealth Health;
    public readonly FakeAiClient Client = new();

    public AiProxyTestKit(PostgresDatabase db)
    {
        this.db = db;
        Health = new AiProviderHealth(Clock);
    }

    public async Task<T> RunAsync<T>(Func<AiProxyService, Task<T>> action)
    {
        await using var ctx = ModelFactory.CreateContext(db.ConnectionString);
        var service = new AiProxyService(new SettingRepository(ctx), new AiUsageRepository(ctx), new SyncRowRepository<AiUsageLog>(ctx),
            new UnitOfWork(ctx), Client, Keys, Health, Clock);
        return await action(service);
    }

    public Task<FakeStreamWriter> ChatAsync(long userId, AiChatRequestDto request) => RunAsync(async s =>
    {
        var w = new FakeStreamWriter();
        await s.ChatAsync(userId, request, w, CancellationToken.None);
        return w;
    });

    /// <summary>Gắn khóa (đã mã hóa) cho 3 model seed. Gọi ở đầu mỗi test (idempotent).</summary>
    public async Task SetKeysAsync(bool primary = true, bool fallback = true, bool image = true)
    {
        await using var c = await db.OpenConnectionAsync();
        await ExecAsync(c, $"UPDATE ai_models SET api_key = '{(primary ? Keys.Protect("k-primary") : "")}' WHERE model = 'deepseek-v4.1-flash'");
        await ExecAsync(c, $"UPDATE ai_models SET api_key = '{(fallback ? Keys.Protect("k-fallback") : "")}' WHERE model = 'vgpt/gpt-6.1-sol'");
        await ExecAsync(c, $"UPDATE ai_models SET api_key = '{(image ? "k-image-ban-ro" : "")}' WHERE model = 'bh5/gemini-3.1-flash-lite-image'");
        await ExecAsync(c, "UPDATE ai_models SET input_price_per_1m = 0.5, output_price_per_1m = 2 WHERE model = 'deepseek-v4.1-flash'");
    }

    public async Task<long> NewUserAsync()
    {
        await using var c = await db.OpenConnectionAsync();
        return await UserAsync(c);
    }

    public async Task<List<AiUsageLog>> LogsAsync(long userId)
    {
        await using var ctx = ModelFactory.CreateContext(db.ConnectionString);
        return await ctx.AiUsageLogs.AsNoTracking().Where(x => x.UserId == userId).OrderBy(x => x.Id).ToListAsync();
    }

    /// <summary>Chèn sẵn log (đếm quota): <paramref name="createdAtUtc"/> theo UTC.</summary>
    public async Task AddLogsAsync(long userId, int count, string feature, string status, DateTime createdAtUtc)
    {
        await using var c = await db.OpenConnectionAsync();
        for (var i = 0; i < count; i++)
            await ExecAsync(c, "INSERT INTO ai_usage_logs (user_id, uid, feature, provider, model, status, created_at) " +
                $"VALUES ({userId}, gen_random_uuid(), '{feature}', 'deepseek', 'deepseek-v4.1-flash', '{status}', '{createdAtUtc:O}')");
    }

    public static AiChatRequestDto Chat(string feature = "chat", string prompt = "1+1=?") => new(feature, prompt, "Bạn là gia sư");
}
