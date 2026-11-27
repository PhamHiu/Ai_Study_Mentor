using Server_Web_Ai_Study_Mentor.DTOs.Admin;
using Server_Web_Ai_Study_Mentor.Models;

namespace Server_Web_Ai_Study_Mentor.Interfaces.Services;

/// <summary>Quản lý người dùng phía Admin — ADM02 (05 Mục 6). Chỉ thao tác trên tài khoản <c>student</c>.</summary>
public interface IUserService
{
    /// <summary>ADM02.01/02: danh sách học sinh theo tìm kiếm + lọc + sắp xếp, 1 trang.</summary>
    Task<UserListViewModel> GetListAsync(
        string? search, string? status, string? educationLevel, string? sort, int page, CancellationToken ct = default);

    /// <summary>ADM02.03/05: chi tiết 1 học sinh + thống kê; không có ⇒ <c>null</c>.</summary>
    Task<UserDetailDto?> GetDetailAsync(long userId, CancellationToken ct = default);

    /// <summary>ADM02.04: khóa (<paramref name="locked"/> = true) hoặc mở khóa tài khoản. Không có tài khoản học sinh phù hợp ⇒ <c>AppException</c> 404.</summary>
    Task SetLockedAsync(long userId, bool locked, CancellationToken ct = default);
}
