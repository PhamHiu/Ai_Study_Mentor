using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.MentorDB;

/// <summary>DbContext của hệ thống. DbSet và Fluent API sẽ thêm theo từng Entity.</summary>
public class MentorDbContext(DbContextOptions<MentorDbContext> options) : DbContext(options)
{
    public DbSet<User> Users => Set<User>();

    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        base.OnModelCreating(modelBuilder);

        // users — kiểu cột theo ERD (document/ERD_UML_drawio/01_erd.drawio)
        modelBuilder.Entity<User>(e =>
        {
            e.ToTable("users");
            e.HasKey(x => x.UserId);
            e.HasIndex(x => x.Email).IsUnique();
            e.HasIndex(x => x.AuthUserId).IsUnique();
            e.Property(x => x.Email).HasMaxLength(255);
            e.Property(x => x.DisplayName).HasMaxLength(100);
            e.Property(x => x.Role).HasMaxLength(20).HasDefaultValue("student");
            e.Property(x => x.EducationLevel).HasMaxLength(20);
            e.Property(x => x.UrlAvt).HasMaxLength(500);
            e.Property(x => x.ConsentStatus).HasMaxLength(20);
            e.Property(x => x.ExplanationStyle).HasMaxLength(30);
            e.Property(x => x.Subjects).HasColumnType("jsonb");
            e.Property(x => x.FcmToken).HasMaxLength(255);
            e.Property(x => x.Status).HasMaxLength(20).HasDefaultValue("active");
            e.Property(x => x.Level).HasDefaultValue(1);
            e.Property(x => x.RowVersion).HasDefaultValue(1L);
            // Trigger 03 gán sync_seq ⇒ EF không gửi, đọc lại sau khi lưu (users không xóa mềm nên không dùng ISyncRow)
            e.Property(x => x.SyncSeq).HasDefaultValue(0L).ValueGeneratedOnAddOrUpdate();
            e.Property(x => x.CreatedAt).HasDefaultValueSql("now()");
            e.Property(x => x.UpdatedAt).HasDefaultValueSql("now()");
        });
    }
}
