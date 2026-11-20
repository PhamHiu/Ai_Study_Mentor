using Microsoft.Extensions.Configuration;

namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>Cấu hình test: chuỗi kết nối PostgreSQL cài trên máy (User Secrets hoặc biến môi trường).</summary>
internal static class TestConfig
{
    /// <summary>= <c>UserSecretsId</c> trong <c>Server_Web_Ai_Study_Mentor.Tests.csproj</c>.</summary>
    private const string UserSecretsId = "62fd2d9e-c9fd-41e9-ab75-07089f9d1a6d";

    private static readonly Lazy<string> AdminConnection = new(() =>
        new ConfigurationBuilder()
            .AddUserSecrets(UserSecretsId)
            .AddEnvironmentVariables() // CI: ConnectionStrings__TestPostgresAdmin
            .Build()
            .GetConnectionString("TestPostgresAdmin")
        ?? throw new InvalidOperationException(
            "Thiếu chuỗi kết nối test. Trong thư mục Server_Web_Ai_Study_Mentor.Tests chạy: " +
            "dotnet user-secrets set \"ConnectionStrings:TestPostgresAdmin\" \"Host=localhost;Port=5432;Username=postgres;Password=<mật khẩu>\""));

    /// <summary>Kết nối user quản trị (có quyền CREATE / DROP DATABASE).</summary>
    public static string AdminConnectionString => AdminConnection.Value;
}
