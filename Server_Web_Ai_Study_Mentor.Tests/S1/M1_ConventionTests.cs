using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Metadata;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

namespace Server_Web_Ai_Study_Mentor.Tests.S1;

/// <summary>S1-M1-T1 — interface <see cref="ISyncRow"/> + helper cấu hình 5 cột đồng bộ.</summary>
[Trait("Module", "S1-M1")]
[Trait("Task", "S1-M1-T1")]
public class M1_SyncRowConventionTests
{
    [Fact]
    public void ISyncRow_Co5ThuocTinh()
    {
        var props = typeof(ISyncRow).GetProperties().ToDictionary(p => p.Name, p => p.PropertyType);

        Assert.Equal(5, props.Count);
        Assert.Equal(typeof(Guid), props["Uid"]);
        Assert.Equal(typeof(long), props["RowVersion"]);
        Assert.Equal(typeof(long), props["SyncSeq"]);
        Assert.Equal(typeof(bool), props["IsDeleted"]);
        Assert.Equal(typeof(DateTime?), props["DeletedAt"]);
    }

    [Fact]
    public void ConfigureSyncColumns_DungQuyUoc()
    {
        using var ctx = new FakeSyncContext();
        var entity = ModelAssert.Entity<FakeRow>(ctx.GetService<IDesignTimeModel>().Model);

        ModelAssert.SyncColumns(entity);
    }

    // DbContext riêng cho test: 1 entity giả dùng helper, không đụng MentorDbContext
    private sealed class FakeRow : ISyncRow
    {
        public long Id { get; set; }
        public Guid Uid { get; set; }
        public long RowVersion { get; set; }
        public long SyncSeq { get; set; }
        public bool IsDeleted { get; set; }
        public DateTime? DeletedAt { get; set; }
    }

    private sealed class FakeSyncContext : DbContext
    {
        protected override void OnConfiguring(DbContextOptionsBuilder options) =>
            options.UseNpgsql("Host=localhost").UseSnakeCaseNamingConvention();

        protected override void OnModelCreating(ModelBuilder modelBuilder) =>
            modelBuilder.Entity<FakeRow>(e => e.ConfigureSyncColumns());
    }
}

/// <summary>S1-M1-T2 — <c>users</c>: <c>sync_seq</c> do trigger gán, các cột của <c>InitUsers</c> giữ nguyên.</summary>
[Trait("Module", "S1-M1")]
[Trait("Task", "S1-M1-T2")]
public class M1_UserTests
{
    private static readonly Microsoft.EntityFrameworkCore.Metadata.IEntityType Users =
        ModelAssert.Entity<User>(ModelFactory.CreateDesignModel());

    [Fact]
    public void User_SyncSeq_Default0_DoTriggerGan()
    {
        ModelAssert.Column(Users, "sync_seq", "bigint", nullable: false, defaultValue: 0L);
        Assert.Equal(Microsoft.EntityFrameworkCore.Metadata.ValueGenerated.OnAddOrUpdate,
            ModelAssert.Property(Users, "sync_seq").ValueGenerated);
    }

    [Fact]
    public void User_KhongCoCotXoaMem() // users không xóa mềm, auth_user_id là uid
    {
        Assert.False(typeof(ISyncRow).IsAssignableFrom(typeof(User)));
        ModelAssert.NoColumn(Users, "is_deleted");
        ModelAssert.NoColumn(Users, "deleted_at");
        ModelAssert.NoColumn(Users, "uid");
    }

    // Đúng như migration 20261115190155_InitUsers — không được đổi
    [Theory]
    [InlineData("email", "character varying(255)", true, null, null)]
    [InlineData("auth_user_id", "uuid", false, null, null)]
    [InlineData("display_name", "character varying(100)", true, null, null)]
    [InlineData("role", "character varying(20)", false, "student", null)]
    [InlineData("education_level", "character varying(20)", true, null, null)]
    [InlineData("birth_date", "date", true, null, null)]
    [InlineData("url_avt", "character varying(500)", true, null, null)]
    [InlineData("is_minor", "boolean", false, null, null)]
    [InlineData("consent_status", "character varying(20)", true, null, null)]
    [InlineData("explanation_style", "character varying(30)", true, null, null)]
    [InlineData("subjects", "jsonb", true, null, null)]
    [InlineData("total_xp", "bigint", false, null, null)]
    [InlineData("level", "integer", false, 1, null)]
    [InlineData("current_streak", "integer", false, null, null)]
    [InlineData("longest_streak", "integer", false, null, null)]
    [InlineData("fcm_token", "character varying(255)", true, null, null)]
    [InlineData("status", "character varying(20)", false, "active", null)]
    [InlineData("created_at", "timestamp with time zone", false, null, "now()")]
    [InlineData("updated_at", "timestamp with time zone", false, null, "now()")]
    [InlineData("row_version", "bigint", false, 1L, null)]
    public void User_GiuNguyenCotCu(string column, string type, bool nullable, object? defaultValue, string? defaultSql) =>
        ModelAssert.Column(Users, column, type, nullable, defaultValue, defaultSql);

    [Fact]
    public void User_GiuNguyenKhoaVaIndex()
    {
        ModelAssert.PrimaryKey(Users, "user_id");
        ModelAssert.UniqueIndex(Users, "auth_user_id");
        ModelAssert.UniqueIndex(Users, "email");
    }
}
