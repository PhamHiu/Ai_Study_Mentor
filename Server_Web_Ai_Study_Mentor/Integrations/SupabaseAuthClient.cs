using System.Net;
using System.Text.Json;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Interfaces.Integrations;

namespace Server_Web_Ai_Study_Mentor.Integrations;

/// <summary>
/// <see cref="IAuthProvider"/>: <c>POST {Supabase:Url}/auth/v1/token?grant_type=password</c> kèm <c>apikey = Supabase:AnonKey</c>
/// (05 Mục 8). Chỉ lấy <c>user.id</c>; không giữ token của Supabase — Admin dùng Cookie của server.
/// </summary>
public class SupabaseAuthClient(HttpClient http, IConfiguration config) : IAuthProvider
{
    public async Task<Guid?> SignInWithPasswordAsync(string email, string password, CancellationToken ct = default)
    {
        var url = $"{config["Supabase:Url"]?.TrimEnd('/')}/auth/v1/token?grant_type=password";
        using var request = new HttpRequestMessage(HttpMethod.Post, url) { Content = JsonContent.Create(new { email, password }) };
        request.Headers.Add("apikey", config["Supabase:AnonKey"]);

        using var response = await http.SendAsync(request, ct);
        // Sai email / mật khẩu, email chưa xác nhận ⇒ 400
        if (response.StatusCode is HttpStatusCode.BadRequest or HttpStatusCode.Unauthorized) return null;
        if (!response.IsSuccessStatusCode)
            throw new AppException(StatusCodes.Status503ServiceUnavailable, AppConstants.ErrorCodes.Server,
                "Không kết nối được dịch vụ đăng nhập. Vui lòng thử lại sau.");

        using var json = await JsonDocument.ParseAsync(await response.Content.ReadAsStreamAsync(ct), cancellationToken: ct);
        return json.RootElement.TryGetProperty("user", out var user) && user.TryGetProperty("id", out var id)
               && Guid.TryParse(id.GetString(), out var authUserId)
            ? authUserId
            : null;
    }
}
