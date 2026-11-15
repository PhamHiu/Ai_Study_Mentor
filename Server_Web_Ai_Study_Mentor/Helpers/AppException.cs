namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>Lỗi nghiệp vụ có chủ đích: <see cref="ApiExceptionHandler"/> đổi thành <c>ApiResponse.Fail</c> với đúng mã HTTP.</summary>
public class AppException(int statusCode, string errorCode, string message) : Exception(message)
{
    public int StatusCode { get; } = statusCode;
    public string ErrorCode { get; } = errorCode;
}
