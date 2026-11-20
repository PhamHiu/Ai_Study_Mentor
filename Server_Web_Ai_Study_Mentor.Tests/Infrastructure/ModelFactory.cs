using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Metadata;
using Server_Web_Ai_Study_Mentor.MentorDB;

namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>Tạo <see cref="MentorDbContext"/> cấu hình giống <c>Program.cs</c> (Npgsql + snake_case).</summary>
internal static class ModelFactory
{
    public static MentorDbContext CreateContext(string connectionString) =>
        new(new DbContextOptionsBuilder<MentorDbContext>()
            .UseNpgsql(connectionString)
            .UseSnakeCaseNamingConvention()
            .Options);

    /// <summary>
    /// Model thiết kế (đủ kiểu cột, default, độ dài — model runtime thiếu các thông tin này). Không mở kết nối DB.
    /// </summary>
    public static IModel CreateDesignModel()
    {
        using var ctx = CreateContext("Host=localhost");
        return ctx.GetService<IDesignTimeModel>().Model;
    }
}
