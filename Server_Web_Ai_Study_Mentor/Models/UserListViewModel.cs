using Server_Web_Ai_Study_Mentor.DTOs.Admin;

namespace Server_Web_Ai_Study_Mentor.Models;

/// <summary>Trang danh sách người dùng (ADM02.01, ADM02.02) — bộ lọc + phân trang.</summary>
public class UserListViewModel
{
    public IReadOnlyList<UserListItemDto> Items { get; init; } = [];

    /// <summary>Từ khóa tìm theo tên / email / ID.</summary>
    public string? Search { get; init; }

    /// <summary>Lọc trạng thái: <c>null</c> (tất cả) · <c>active</c> · <c>locked</c>.</summary>
    public string? Status { get; init; }

    /// <summary>Lọc cấp học: <c>null</c> · <c>THCS</c> · <c>THPT</c> · <c>DAIHOC</c>.</summary>
    public string? EducationLevel { get; init; }

    /// <summary>Sắp xếp: <c>recent</c> (hoạt động gần đây) · <c>xp</c> · <c>registered</c>.</summary>
    public string Sort { get; init; } = "recent";

    public int Page { get; init; }
    public int PageSize { get; init; }
    public int Total { get; init; }

    /// <summary>Giới hạn hỏi AI / ngày (mặc định) — mẫu số cột "Hỏi AI hôm nay".</summary>
    public int ChatQuotaPerDay { get; init; }

    public int TotalPages => PageSize <= 0 ? 1 : (int)Math.Ceiling((double)Total / PageSize);
    public int FromRow => Total == 0 ? 0 : (Page - 1) * PageSize + 1;
    public int ToRow => Math.Min(Page * PageSize, Total);
}
