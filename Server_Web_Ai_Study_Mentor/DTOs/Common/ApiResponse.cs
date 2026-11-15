namespace Server_Web_Ai_Study_Mentor.DTOs.Common;

/// <summary>Khung response chung cho mọi API /api/v1/* (Mục 5.1).</summary>
public class ApiResponse<T>
{
    public bool Success { get; set; }
    public string? Message { get; set; }
    public T? Data { get; set; }
    public string? ErrorCode { get; set; }

    public static ApiResponse<T> Ok(T? data, string? message = null) =>
        new() { Success = true, Data = data, Message = message };

    public static ApiResponse<T> Fail(string message, string errorCode) =>
        new() { Success = false, Message = message, ErrorCode = errorCode };
}
