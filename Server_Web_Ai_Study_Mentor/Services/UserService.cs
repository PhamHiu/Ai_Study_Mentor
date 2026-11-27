using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.Models;
using static Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Services;

/// <summary>Xem <see cref="IUserService"/>. Chỉ đọc + khóa/mở tài khoản <c>student</c> (ADM02). Không đụng tới luồng đồng bộ.</summary>
public class UserService(IUserRepository users, TimeProvider time) : IUserService
{
    /// <summary>Số học sinh hiện mỗi trang danh sách.</summary>
    private const int PageSize = 20;
    /// <summary>Giới hạn hỏi AI / ngày — mẫu số cột "Hỏi AI hôm nay" (không chặn ở màn admin, chỉ để hiển thị).</summary>
    private const int ChatQuotaPerDay = 30;

    private static readonly string[] AllowedSorts = ["recent", "xp", "registered"];

    public async Task<UserListViewModel> GetListAsync(
        string? search, string? status, string? educationLevel, string? sort, int page, CancellationToken ct = default)
    {
        var normalizedSort = sort is not null && AllowedSorts.Contains(sort) ? sort : "recent";
        var normalizedStatus = status is UserStatus.Active or UserStatus.Locked ? status : null;
        var normalizedEdu = educationLevel is EducationLevel.Thcs or EducationLevel.Thpt or EducationLevel.DaiHoc
            ? educationLevel : null;
        var currentPage = page < 1 ? 1 : page;

        var (items, total) = await users.SearchAsync(
            search, normalizedStatus, normalizedEdu, normalizedSort,
            (currentPage - 1) * PageSize, PageSize, TodayStartUtc(), ct);

        return new UserListViewModel
        {
            Items = items,
            Search = search,
            Status = normalizedStatus,
            EducationLevel = normalizedEdu,
            Sort = normalizedSort,
            Page = currentPage,
            PageSize = PageSize,
            Total = total,
            ChatQuotaPerDay = ChatQuotaPerDay
        };
    }

    public Task<DTOs.Admin.UserDetailDto?> GetDetailAsync(long userId, CancellationToken ct = default) =>
        users.GetDetailAsync(userId, ct);

    public async Task SetLockedAsync(long userId, bool locked, CancellationToken ct = default)
    {
        var status = locked ? UserStatus.Locked : UserStatus.Active;
        var affected = await users.SetStatusAsync(userId, status, ct);
        if (affected == 0)
            throw new AppException(StatusCodes.Status404NotFound, ErrorCodes.Validation,
                "Không tìm thấy tài khoản học sinh phù hợp.");
    }

    /// <summary>00:00 hôm nay theo giờ VN, quy về UTC — mốc đếm "Hỏi AI hôm nay".</summary>
    private DateTime TodayStartUtc()
    {
        var vnMidnight = VietnamTime.FromUtc(time.GetUtcNow().UtcDateTime).Date;
        return VietnamTime.ToUtc(vnMidnight);
    }
}
