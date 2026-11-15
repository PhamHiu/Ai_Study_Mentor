using System.ComponentModel.DataAnnotations;

namespace Server_Web_Ai_Study_Mentor.DTOs.Account;

/// <summary>Body của <c>PUT /api/v1/me/fcm-token</c> (05 Mục 5.8). Khớp <c>UpdateFcmTokenRequestDto.kt</c> của app.</summary>
public class UpdateFcmTokenRequestDto
{
    [Required, MaxLength(255)]
    public string FcmToken { get; set; } = "";
}
