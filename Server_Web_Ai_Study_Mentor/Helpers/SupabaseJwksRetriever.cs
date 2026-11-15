using Microsoft.IdentityModel.Protocols;
using Microsoft.IdentityModel.Protocols.OpenIdConnect;
using Microsoft.IdentityModel.Tokens;

namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>
/// Tải khóa công khai từ <c>{Supabase:Url}/auth/v1/.well-known/jwks.json</c> để JwtBearer kiểm chữ ký
/// (không cần giữ JWT secret). JwtBearer tự cache và tự tải lại khi Supabase xoay khóa.
/// </summary>
public class SupabaseJwksRetriever : IConfigurationRetriever<OpenIdConnectConfiguration>
{
    public async Task<OpenIdConnectConfiguration> GetConfigurationAsync(string address, IDocumentRetriever retriever, CancellationToken cancel)
    {
        var json = await retriever.GetDocumentAsync(address, cancel);
        var config = new OpenIdConnectConfiguration();
        foreach (var key in new JsonWebKeySet(json).GetSigningKeys()) config.SigningKeys.Add(key);
        return config;
    }
}
