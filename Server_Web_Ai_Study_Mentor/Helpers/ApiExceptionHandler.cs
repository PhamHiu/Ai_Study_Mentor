using Microsoft.AspNetCore.Diagnostics;
using Server_Web_Ai_Study_Mentor.DTOs.Common;

namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>Lỗi ở <c>/api/*</c> ⇒ JSON <see cref="ApiResponse{T}"/> (05 Mục 5.1). Trang Web Admin để middleware mặc định xử lý.</summary>
public class ApiExceptionHandler(ILogger<ApiExceptionHandler> logger) : IExceptionHandler
{
    public async ValueTask<bool> TryHandleAsync(HttpContext context, Exception exception, CancellationToken ct)
    {
        // ExceptionHandlerMiddleware đã đổi Request.Path sang trang lỗi trước khi gọi handler ⇒ lấy đường dẫn gốc từ feature
        var path = context.Features.Get<IExceptionHandlerFeature>()?.Path ?? context.Request.Path.Value;
        if (path is null || !new PathString(path).StartsWithSegments("/api")) return false;

        var (status, body) = exception is AppException app
            ? (app.StatusCode, ApiResponse<object>.Fail(app.Message, app.ErrorCode))
            : (StatusCodes.Status500InternalServerError, ApiResponse<object>.Fail("Lỗi máy chủ", AppConstants.ErrorCodes.Server));

        if (exception is not AppException) logger.LogError(exception, "Lỗi không lường trước ở {Path}", path);

        context.Response.StatusCode = status;
        await context.Response.WriteAsJsonAsync(body, ct);
        return true;
    }
}
