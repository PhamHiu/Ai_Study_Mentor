using System.ComponentModel.DataAnnotations;

namespace Server_Web_Ai_Study_Mentor.Models;

/// <summary>Form đăng nhập Admin (<c>Views/Login/Index.cshtml</c>).</summary>
public class LoginViewModel
{
    [Required(ErrorMessage = "Vui lòng nhập email")]
    [EmailAddress(ErrorMessage = "Email không hợp lệ")]
    public string Email { get; set; } = "";

    [Required(ErrorMessage = "Vui lòng nhập mật khẩu")]
    [DataType(DataType.Password)]
    public string Password { get; set; } = "";

    /// <summary>Trang muốn vào trước khi bị chuyển sang đăng nhập.</summary>
    public string? ReturnUrl { get; set; }
}
