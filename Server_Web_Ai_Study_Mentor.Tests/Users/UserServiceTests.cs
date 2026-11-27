using Server_Web_Ai_Study_Mentor.DTOs.Admin;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Services;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.Users;

/// <summary>
/// UserService (ADM02): chuẩn hóa tham số lọc/sắp xếp trước khi gọi repository, kẹp số trang, tính mốc "hôm nay" theo giờ VN,
/// và khóa/mở chỉ ánh xạ sang <c>active/locked</c> + báo 404 khi không có học sinh phù hợp.
/// Repository được giả lập (<see cref="FakeUserRepository"/>) ⇒ không cần DB; test đúng phần logic của service.
/// </summary>
[Trait("Module", "User")]
public class UserServiceTests
{
    /// <summary>Mốc cố định: 04/03/2030 02:00 UTC = 09:00 giờ VN ⇒ 00:00 VN hôm đó = 03/03/2030 17:00 UTC.</summary>
    private static readonly DateTimeOffset NowUtc = new(2030, 3, 4, 2, 0, 0, TimeSpan.Zero);
    private static readonly DateTime ExpectedTodayStartUtc = new(2030, 3, 3, 17, 0, 0, DateTimeKind.Utc);

    private static UserService Service(FakeUserRepository repo) =>
        new(repo, new FixedClock(NowUtc));

    [Fact]
    public async Task GetListAsync_ThamSoHopLe_TruyenThangVaMoc_HomNayTheoGioVN()
    {
        var repo = new FakeUserRepository { Total = 7 };
        var vm = await Service(repo).GetListAsync("an", UserStatus.Locked, EducationLevel.Thpt, "xp", page: 2);

        Assert.Equal("an", repo.LastSearch);
        Assert.Equal(UserStatus.Locked, repo.LastStatus);
        Assert.Equal(EducationLevel.Thpt, repo.LastEducationLevel);
        Assert.Equal("xp", repo.LastSort);
        Assert.Equal(20, repo.LastSkip);   // trang 2, mỗi trang 20 ⇒ bỏ 20 dòng
        Assert.Equal(20, repo.LastTake);
        Assert.Equal(ExpectedTodayStartUtc, repo.LastTodayStartUtc);

        Assert.Equal(2, vm.Page);
        Assert.Equal(20, vm.PageSize);
        Assert.Equal(7, vm.Total);
        Assert.Equal(30, vm.ChatQuotaPerDay);
        Assert.Equal("xp", vm.Sort);
    }

    [Theory]
    [InlineData("linh-tinh", "recent")]  // sort lạ ⇒ mặc định
    [InlineData(null, "recent")]
    [InlineData("registered", "registered")]
    public async Task GetListAsync_ChuanHoaSort(string? input, string expected)
    {
        var repo = new FakeUserRepository();
        var vm = await Service(repo).GetListAsync(null, null, null, input, 1);
        Assert.Equal(expected, repo.LastSort);
        Assert.Equal(expected, vm.Sort);
    }

    [Theory]
    [InlineData("active", "active")]
    [InlineData("locked", "locked")]
    [InlineData("deleted", null)]   // trạng thái không hợp lệ ⇒ bỏ lọc
    [InlineData("", null)]
    public async Task GetListAsync_ChuanHoaStatus(string? input, string? expected)
    {
        var repo = new FakeUserRepository();
        await Service(repo).GetListAsync(null, input, null, null, 1);
        Assert.Equal(expected, repo.LastStatus);
    }

    [Theory]
    [InlineData("THCS", "THCS")]
    [InlineData("DAIHOC", "DAIHOC")]
    [InlineData("TIEUHOC", null)]   // cấp học không có trong ERD ⇒ bỏ lọc
    public async Task GetListAsync_ChuanHoaCapHoc(string? input, string? expected)
    {
        var repo = new FakeUserRepository();
        await Service(repo).GetListAsync(null, null, input, null, 1);
        Assert.Equal(expected, repo.LastEducationLevel);
    }

    [Theory]
    [InlineData(0, 1, 0)]     // page < 1 ⇒ 1, skip 0
    [InlineData(-5, 1, 0)]
    [InlineData(3, 3, 40)]    // trang 3 ⇒ bỏ 40
    public async Task GetListAsync_KepSoTrang(int input, int expectedPage, int expectedSkip)
    {
        var repo = new FakeUserRepository();
        var vm = await Service(repo).GetListAsync(null, null, null, null, input);
        Assert.Equal(expectedPage, vm.Page);
        Assert.Equal(expectedSkip, repo.LastSkip);
    }

    [Fact]
    public async Task GetDetailAsync_TraThangKetQuaCuaRepository()
    {
        var detail = Detail(42);
        var repo = new FakeUserRepository { Detail = detail };
        Assert.Same(detail, await Service(repo).GetDetailAsync(42));
        Assert.Equal(42, repo.LastDetailId);
    }

    [Theory]
    [InlineData(true, "locked")]
    [InlineData(false, "active")]
    public async Task SetLockedAsync_AnhXaDungTrangThai(bool locked, string expected)
    {
        var repo = new FakeUserRepository { AffectedRows = 1 };
        await Service(repo).SetLockedAsync(10, locked);
        Assert.Equal(10, repo.LastSetStatusUserId);
        Assert.Equal(expected, repo.LastSetStatus);
    }

    [Fact]
    public async Task SetLockedAsync_KhongCoHocSinhPhuHop_Bao404()
    {
        var repo = new FakeUserRepository { AffectedRows = 0 };   // repo lọc role = student ⇒ 0 dòng
        var e = await Assert.ThrowsAsync<AppException>(() => Service(repo).SetLockedAsync(999, true));
        Assert.Equal((404, ErrorCodes.Validation), (e.StatusCode, e.ErrorCode));
    }

    private static UserDetailDto Detail(long id) => new(
        id, Guid.NewGuid(), "a@b.c", "Tên", EducationLevel.Thpt, null, null,
        1, 0, 0, 0, false, UserStatus.Active, DateTime.UtcNow, DateTime.UtcNow, 0, 0, 0, null);

    private sealed class FixedClock(DateTimeOffset now) : TimeProvider
    {
        public override DateTimeOffset GetUtcNow() => now;
    }

    /// <summary>Ghi lại tham số nhận được; trả dữ liệu cấu hình sẵn. Các phương thức ngoài ADM02 không dùng ở đây.</summary>
    private sealed class FakeUserRepository : IUserRepository
    {
        public int Total { get; init; }
        public UserDetailDto? Detail { get; init; }
        public int AffectedRows { get; init; }

        public string? LastSearch, LastStatus, LastEducationLevel, LastSort, LastSetStatus;
        public int LastSkip, LastTake;
        public DateTime LastTodayStartUtc;
        public long LastDetailId, LastSetStatusUserId;

        public Task<(IReadOnlyList<UserListItemDto> Items, int Total)> SearchAsync(
            string? search, string? status, string? educationLevel, string sort,
            int skip, int take, DateTime todayStartUtc, CancellationToken ct = default)
        {
            (LastSearch, LastStatus, LastEducationLevel, LastSort) = (search, status, educationLevel, sort);
            (LastSkip, LastTake, LastTodayStartUtc) = (skip, take, todayStartUtc);
            return Task.FromResult<(IReadOnlyList<UserListItemDto>, int)>(([], Total));
        }

        public Task<UserDetailDto?> GetDetailAsync(long userId, CancellationToken ct = default)
        {
            LastDetailId = userId;
            return Task.FromResult(Detail);
        }

        public Task<int> SetStatusAsync(long userId, string status, CancellationToken ct = default)
        {
            (LastSetStatusUserId, LastSetStatus) = (userId, status);
            return Task.FromResult(AffectedRows);
        }

        public Task<User?> GetByAuthUserIdAsync(Guid authUserId, CancellationToken ct = default) => throw new NotSupportedException();
        public Task<User?> GetByIdAsync(long userId, CancellationToken ct = default) => throw new NotSupportedException();
        public Task RecalculateTotalXpAsync(long userId, CancellationToken ct = default) => throw new NotSupportedException();
        public Task<List<long>> GetActiveStudentIdsAsync(CancellationToken ct = default) => throw new NotSupportedException();
        public Task TouchAsync(long userId, CancellationToken ct = default) => throw new NotSupportedException();
    }
}
