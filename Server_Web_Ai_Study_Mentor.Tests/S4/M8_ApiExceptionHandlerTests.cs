using System.Text.Json;
using Microsoft.AspNetCore.Diagnostics;
using Microsoft.AspNetCore.Http;
using Microsoft.Extensions.Logging.Abstractions;
using Server_Web_Ai_Study_Mentor.Helpers;
using C = Server_Web_Ai_Study_Mentor.Helpers.AppConstants;

namespace Server_Web_Ai_Study_Mentor.Tests.S4;

/// <summary>
/// S4-M8-T2 — lỗi ở <c>/api/*</c> ⇒ JSON <c>ApiResponse</c> (05 Mục 5.1). Phát hiện khi kiểm tay push (22/11):
/// <c>ExceptionHandlerMiddleware</c> đổi <c>Request.Path</c> sang <c>/Home/Error</c> TRƯỚC khi gọi <c>IExceptionHandler</c>
/// ⇒ handler phải đọc đường dẫn gốc từ <see cref="IExceptionHandlerFeature"/>, nếu không trả HTML 500.
/// </summary>
[Trait("Module", "S4-M8")]
[Trait("Task", "S4-M8-T2")]
public class M8_ApiExceptionHandlerTests
{
    private sealed class Feature(string path, Exception error) : IExceptionHandlerFeature
    {
        public Exception Error { get; } = error;
        public string Path { get; } = path;
    }

    /// <summary>Dựng HttpContext như lúc middleware gọi handler: Path đã bị đổi, đường dẫn gốc nằm ở feature.</summary>
    private static DefaultHttpContext ContextAsMiddleware(string originalPath, Exception error)
    {
        var context = new DefaultHttpContext();
        context.Request.Path = "/Home/Error";
        context.Features.Set<IExceptionHandlerFeature>(new Feature(originalPath, error));
        context.Response.Body = new MemoryStream();
        return context;
    }

    private static async Task<(bool Handled, int Status, JsonElement Body)> HandleAsync(string originalPath, Exception error)
    {
        var context = ContextAsMiddleware(originalPath, error);
        var handled = await new ApiExceptionHandler(NullLogger<ApiExceptionHandler>.Instance).TryHandleAsync(context, error, CancellationToken.None);
        context.Response.Body.Position = 0;
        var body = context.Response.Body.Length == 0 ? default : JsonDocument.Parse(context.Response.Body).RootElement.Clone();
        return (handled, context.Response.StatusCode, body);
    }

    [Fact]
    public async Task AppException_OApi_TraJsonDungMa()
    {
        var (handled, status, body) = await HandleAsync("/api/v1/sync/push",
            new AppException(400, C.ErrorCodes.Validation, "Thiếu changes"));

        Assert.True(handled);
        Assert.Equal(400, status);
        Assert.False(body.GetProperty("success").GetBoolean());
        Assert.Equal(C.ErrorCodes.Validation, body.GetProperty("errorCode").GetString());
        Assert.Equal("Thiếu changes", body.GetProperty("message").GetString());
    }

    [Fact]
    public async Task ExceptionLa_OApi_500Json_ServerError()
    {
        var (handled, status, body) = await HandleAsync("/api/v1/config", new InvalidOperationException("bug"));

        Assert.True(handled);
        Assert.Equal(500, status);
        Assert.Equal(C.ErrorCodes.Server, body.GetProperty("errorCode").GetString());
    }

    [Fact]
    public async Task NgoaiApi_DeMiddlewareMacDinh()
    {
        var (handled, _, _) = await HandleAsync("/Admin/Users", new InvalidOperationException("bug"));

        Assert.False(handled); // trang Web Admin ⇒ trang lỗi HTML
    }
}
