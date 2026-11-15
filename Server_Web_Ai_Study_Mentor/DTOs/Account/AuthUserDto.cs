namespace Server_Web_Ai_Study_Mentor.DTOs.Account;

/// <summary>
/// Thông tin định danh của 1 user — chỉ dùng nội bộ server (<c>UserClaimsTransformation</c>, Admin login),
/// không trả ra API nên app không có DTO tương ứng.
/// </summary>
public record AuthUserDto(long UserId, string Role, string Status);
