using Microsoft.EntityFrameworkCore;
using Npgsql;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>S1-M0-T4 — hạ tầng test chạy được: model thiết kế (không cần DB) và DB PostgreSQL tạm.</summary>
[Trait("Module", "S1-M0")]
[Trait("Task", "S1-M0-T4")]
public class InfrastructureSmokeTests
{
    [Fact]
    public void ModelFactory_TaoDuocModelThietKe()
    {
        var model = ModelFactory.CreateDesignModel();

        var user = model.FindEntityType(typeof(User));
        Assert.NotNull(user);
        Assert.Equal("users", user.GetTableName());
    }

    [Fact]
    public async Task PostgresDatabase_TaoDbTam_ApMigration_CoBangUsers()
    {
        await using var db = await PostgresDatabase.CreateAsync();

        Assert.True(await db.TableExistsAsync("public", "users"));
    }

    [Fact]
    public async Task PostgresDatabase_CoSchemaAuthGia()
    {
        await using var db = await PostgresDatabase.CreateAsync();

        Assert.True(await db.TableExistsAsync("auth", "users"));
    }

    [Fact]
    public async Task PostgresDatabase_ChayScript01_KhongLoi()
    {
        await using var db = await PostgresDatabase.CreateAsync();

        await db.RunScriptAsync("01_auth_user_trigger.sql");

        // Trigger 01 tạo dòng public.users khi có tài khoản auth mới
        await using var conn = await db.OpenConnectionAsync();
        await using (var insert = new NpgsqlCommand(
            "INSERT INTO auth.users (id, email, raw_user_meta_data) VALUES (gen_random_uuid(), 'a@test.vn', '{\"display_name\":\"An\"}')", conn))
            await insert.ExecuteNonQueryAsync();
        await using var count = new NpgsqlCommand("SELECT count(*) FROM public.users WHERE email = 'a@test.vn'", conn);
        Assert.Equal(1L, (long)(await count.ExecuteScalarAsync())!);
    }
}
