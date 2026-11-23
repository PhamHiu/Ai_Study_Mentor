using Microsoft.Extensions.Logging.Abstractions;
using Server_Web_Ai_Study_Mentor.DTOs.Records;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Integrations;
using Server_Web_Ai_Study_Mentor.Models;
using Server_Web_Ai_Study_Mentor.Repositories;
using Server_Web_Ai_Study_Mentor.Services;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;
using static Server_Web_Ai_Study_Mentor.Tests.Infrastructure.SqlSeed;

namespace Server_Web_Ai_Study_Mentor.Tests.Notifications;

/// <summary>
/// NotificationService (05 giai đoạn 8, sơ đồ 07_seq_fcm_notification): tạo 1 dòng / học sinh đang hoạt động, gửi ngay / hẹn giờ,
/// token hỏng ⇒ xóa token, lỗi tạm ⇒ giữ scheduled, chỉ sửa / xóa khi chưa gửi, app pull thấy thông báo đã gửi.
/// Người nhận = MỌI học sinh đang hoạt động ⇒ mỗi test 1 DB tạm riêng để đếm chính xác. Push dùng <see cref="FakePush"/>.
/// </summary>
[Trait("Module", "Notification")]
public class NotificationServiceTests
{
    [Fact]
    public async Task GuiNgay_MoiHocSinhDangHoatDong1Dong_CoTokenThiPush()
    {
        await using var env = await Env.CreateAsync();
        var admin = await env.AdminAsync();
        var a = await env.StudentAsync(token: "tok-a");
        var b = await env.StudentAsync(token: null);
        await env.StudentAsync(token: "tok-locked", locked: true);

        var id = await env.Service().CreateAsync(admin, Form(sendNow: true));

        Assert.Equal(2, await env.CountAsync("true"));                                   // không gửi cho admin, user bị khóa
        Assert.Equal(2, await env.CountAsync($"status = 'sent' AND sent_at IS NOT NULL AND created_by_admin = {admin}"));
        Assert.Equal(1, await env.CountAsync($"user_id = {a}"));
        Assert.Equal(1, await env.CountAsync($"user_id = {b}"));                         // không token vẫn vào hộp thư
        var call = Assert.Single(env.Push.Calls);
        Assert.Equal(("tok-a", "Tiêu đề thử", "Nội dung thử", "system"), call);

        var group = await env.Service().GetAsync(id);
        Assert.NotNull(group);
        Assert.Equal((2, 2, 0), (group.RecipientCount, group.SentCount, group.ReadCount));
        Assert.False(group.Editable);
    }

    [Fact]
    public async Task HenGio_ChuaDenGioKhongGui_DenGioJobGui()
    {
        await using var env = await Env.CreateAsync();
        var admin = await env.AdminAsync();
        await env.StudentAsync(token: "tok-a");

        var id = await env.Service().CreateAsync(admin, Form(sendNow: false, inHours: 1));
        Assert.Equal(1, await env.CountAsync("status = 'scheduled' AND sent_at IS NULL"));
        Assert.Empty(env.Push.Calls);

        Assert.Equal(0, await env.Service().SendDueAsync());                               // job chạy trước giờ hẹn
        env.Clock.Advance(TimeSpan.FromMinutes(61));
        Assert.Equal(1, await env.Service().SendDueAsync());                               // đến giờ
        Assert.Equal(0, await env.Service().SendDueAsync());                               // không gửi trùng

        Assert.Single(env.Push.Calls);
        Assert.True((await env.Service().GetAsync(id))!.FullySent);
    }

    [Fact]
    public async Task TokenHong_XoaToken_VanDanhDauDaGui()
    {
        await using var env = await Env.CreateAsync();
        var admin = await env.AdminAsync();
        var a = await env.StudentAsync(token: "tok-dead");
        env.Push.Results.Enqueue(PushResult.InvalidToken);

        await env.Service().CreateAsync(admin, Form(sendNow: true));

        Assert.Equal(1, await env.CountAsync($"user_id = {a} AND status = 'sent'"));
        Assert.Null(await env.ScalarAsync($"SELECT fcm_token FROM users WHERE user_id = {a}"));  // sơ đồ 07 bước 18
    }

    [Fact]
    public async Task LoiTam_GiuScheduled_LuotSauGuiLai()
    {
        await using var env = await Env.CreateAsync();
        var admin = await env.AdminAsync();
        await env.StudentAsync(token: "tok-a");
        env.Push.Results.Enqueue(PushResult.RetryLater);

        var id = await env.Service().CreateAsync(admin, Form(sendNow: true));
        Assert.Equal(1, await env.CountAsync("status = 'scheduled'"));                     // sơ đồ 07 bước 20
        Assert.Equal((0, false), ((await env.Service().GetAsync(id))!.SentCount, (await env.Service().GetAsync(id))!.FullySent));

        Assert.Equal(1, await env.Service().SendDueAsync());                               // job lượt sau
        Assert.Equal(2, env.Push.Calls.Count);
        Assert.Equal(1, await env.CountAsync("status = 'sent'"));
    }

    [Fact]
    public async Task SuaXoa_ChiKhiChuaGui()
    {
        await using var env = await Env.CreateAsync();
        var admin = await env.AdminAsync();
        await env.StudentAsync(token: "tok-a");
        await env.StudentAsync(token: "tok-b");

        var id = await env.Service().CreateAsync(admin, Form(sendNow: false, inHours: 2));
        var edit = Form(sendNow: false, inHours: 3);
        edit.Title = "Tiêu đề mới";
        await env.Service().UpdateAsync(id, edit);
        Assert.Equal(2, await env.CountAsync("title = 'Tiêu đề mới' AND row_version = 2 AND status = 'scheduled'"));
        Assert.Empty(env.Push.Calls);

        await env.Service().DeleteAsync(id);
        Assert.Equal(2, await env.CountAsync("is_deleted AND deleted_at IS NOT NULL"));    // xóa mềm (11 Mục 3.7)
        Assert.Null(await env.Service().GetAsync(id));
        Assert.Equal(0, await env.Service().SendDueAsync());                               // đã xóa thì không gửi

        // Đã gửi ⇒ không sửa / xóa được (ADM04.04)
        var sentId = await env.Service().CreateAsync(admin, Form(sendNow: true));
        var e1 = await Assert.ThrowsAsync<AppException>(() => env.Service().UpdateAsync(sentId, Form(sendNow: true)));
        var e2 = await Assert.ThrowsAsync<AppException>(() => env.Service().DeleteAsync(sentId));
        Assert.Equal((400, 400), (e1.StatusCode, e2.StatusCode));
    }

    [Theory]
    [InlineData("lạ", "Tiêu đề", "Nội dung", true, 0)]       // loại không có trong ERD
    [InlineData("system", "  ", "Nội dung", true, 0)]        // tiêu đề rỗng
    [InlineData("system", "Tiêu đề", "", true, 0)]           // nội dung rỗng
    [InlineData("system", "Tiêu đề", "Nội dung", false, -1)] // hẹn giờ trong quá khứ
    public async Task DuLieuSai_400_KhongTaoDong(string type, string title, string body, bool sendNow, int inHours)
    {
        await using var env = await Env.CreateAsync();
        var admin = await env.AdminAsync();
        await env.StudentAsync(token: "tok-a");
        var form = Form(sendNow, inHours);
        (form.Type, form.Title, form.Body) = (type, title, body);

        var e = await Assert.ThrowsAsync<AppException>(() => env.Service().CreateAsync(admin, form));

        Assert.Equal((400, AppConstants.ErrorCodes.Validation), (e.StatusCode, e.ErrorCode));
        Assert.Equal(0, await env.CountAsync("true"));
    }

    [Fact]
    public async Task AppPull_ChiThayThongBaoDaGui()
    {
        await using var env = await Env.CreateAsync();
        var admin = await env.AdminAsync();
        var a = await env.StudentAsync(token: "tok-a");
        var kit = new SyncTestKit(env.Db.Db);

        await env.Service().CreateAsync(admin, Form(sendNow: false, inHours: 1));
        Assert.Empty((await kit.PullAllAsync(a, AppConstants.SyncEntity.Notification)).Items);   // chưa gửi ⇒ app chưa thấy

        env.Clock.Advance(TimeSpan.FromHours(2));
        await env.Service().SendDueAsync();
        var item = Assert.Single((await kit.PullAllAsync(a, AppConstants.SyncEntity.Notification)).Items);
        var dto = SyncTestKit.Data<NotificationDto>(item);
        Assert.Equal(("system", "Tiêu đề thử", "Nội dung thử", false), (dto.Type, dto.Title, dto.Body, dto.IsRead));
        Assert.NotNull(dto.SentAt);
    }

    [Fact]
    public async Task DanhSach_LocVaThongKe()
    {
        await using var env = await Env.CreateAsync();
        var admin = await env.AdminAsync();
        var a = await env.StudentAsync(token: "tok-a");
        await env.StudentAsync(token: "tok-b");

        await env.Service().CreateAsync(admin, Form(sendNow: true));
        env.Clock.Advance(TimeSpan.FromSeconds(1));                                        // created_at khác nhau ⇒ 2 lần gửi
        await env.Service().CreateAsync(admin, Form(sendNow: false, inHours: 5));
        await env.ExecAsync($"UPDATE notifications SET is_read = true WHERE user_id = {a} AND status = 'sent'");

        var all = await env.Service().GetListAsync(null);
        Assert.Equal(2, all.Groups.Count);
        Assert.Equal((1, 2), (all.ScheduledCount, all.ReceivedCount));
        Assert.Equal(50, all.ReadRate);
        Assert.Single((await env.Service().GetListAsync("scheduled")).Groups);
        Assert.Single((await env.Service().GetListAsync("sent")).Groups);
    }

    // ── Hạ tầng ──

    private static NotificationFormViewModel Form(bool sendNow, int inHours = 0) => new()
    {
        Type = "system",
        Title = "Tiêu đề thử",
        Body = "Nội dung thử",
        SendNow = sendNow,
        // Admin nhập giờ VN; Env.Clock bắt đầu ở Env.Start
        ScheduledAt = sendNow ? null : VietnamTime.FromUtc(Env.Start.UtcDateTime.AddHours(inHours))
    };

    /// <summary>Đồng hồ chỉnh được ⇒ thử "đến giờ hẹn" mà không phải chờ.</summary>
    private sealed class Clock(DateTimeOffset start) : TimeProvider
    {
        private DateTimeOffset _now = start;
        public void Advance(TimeSpan by) => _now += by;
        public override DateTimeOffset GetUtcNow() => _now;
    }

    /// <summary>Thay Firebase: ghi lại mỗi lần gửi; kết quả lấy lần lượt từ <see cref="Results"/>, hết thì <see cref="PushResult.Sent"/>.</summary>
    private sealed class FakePush : IPushSender
    {
        public List<(string Token, string Title, string Body, string Type)> Calls { get; } = [];
        public Queue<PushResult> Results { get; } = new();

        public Task<PushResult> SendAsync(string fcmToken, string title, string body, string type, CancellationToken ct = default)
        {
            Calls.Add((fcmToken, title, body, type));
            return Task.FromResult(Results.TryDequeue(out var r) ? r : PushResult.Sent);
        }
    }

    private sealed class Env : IAsyncDisposable
    {
        /// <summary>Mốc thời gian cố định của test (UTC).</summary>
        public static readonly DateTimeOffset Start = new(2030, 3, 4, 2, 0, 0, TimeSpan.Zero);

        public SeededDbFixture Db { get; } = new();
        public Clock Clock { get; } = new(Start);
        public FakePush Push { get; } = new();

        public static async Task<Env> CreateAsync()
        {
            var env = new Env();
            await env.Db.InitializeAsync();
            return env;
        }

        /// <summary>1 "request": context mới + service thật (như Program.cs).</summary>
        public NotificationService Service()
        {
            var ctx = ModelFactory.CreateContext(Db.Db.ConnectionString);
            return new NotificationService(new NotificationRepository(ctx), new UserRepository(ctx), new UnitOfWork(ctx),
                Push, Clock, NullLogger<NotificationService>.Instance);
        }

        public async Task<long> StudentAsync(string? token, bool locked = false)
        {
            await using var c = await Db.Db.OpenConnectionAsync();
            var id = await UserAsync(c);
            await SqlSeed.ExecAsync(c, $"UPDATE users SET fcm_token ={(token is null ? "NULL" : $"'{token}'")}, " +
                               $"status = '{(locked ? "locked" : "active")}' WHERE user_id = {id}");
            return id;
        }

        public async Task<long> AdminAsync()
        {
            await using var c = await Db.Db.OpenConnectionAsync();
            var id = await UserAsync(c);
            await SqlSeed.ExecAsync(c, $"UPDATE users SET role = 'admin' WHERE user_id = {id}");
            return id;
        }

        public async Task<long> CountAsync(string where)
        {
            await using var c = await Db.Db.OpenConnectionAsync();
            return await SqlSeed.CountAsync(c, "notifications", where);
        }

        public async Task<object?> ScalarAsync(string sql)
        {
            await using var c = await Db.Db.OpenConnectionAsync();
            var v = await SqlSeed.ScalarAsync(c, sql);
            return v is DBNull ? null : v;
        }

        public async Task ExecAsync(string sql)
        {
            await using var c = await Db.Db.OpenConnectionAsync();
            await SqlSeed.ExecAsync(c, sql);
        }

        public async ValueTask DisposeAsync() => await Db.DisposeAsync();
    }
}
