using Microsoft.EntityFrameworkCore;

namespace Server_Web_Ai_Study_Mentor.MentorDB;

/// <summary>DbContext của hệ thống. DbSet và Fluent API sẽ thêm theo từng Entity.</summary>
public class MentorDbContext(DbContextOptions<MentorDbContext> options) : DbContext(options)
{
    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        base.OnModelCreating(modelBuilder);
    }
}
