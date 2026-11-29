using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.MentorDB;

/// <summary>DbContext của hệ thống. DbSet và Fluent API sẽ thêm theo từng Entity.</summary>
public class MentorDbContext(DbContextOptions<MentorDbContext> options) : DbContext(options)
{
    public DbSet<User> Users => Set<User>();

    // ── Chat ──
    public DbSet<Conversation> Conversations => Set<Conversation>();
    public DbSet<Message> Messages => Set<Message>();
    public DbSet<ConversationSummary> ConversationSummaries => Set<ConversationSummary>();

    // ── Game ──
    public DbSet<Game> Games => Set<Game>();
    public DbSet<Quiz> Quizzes => Set<Quiz>();
    public DbSet<Question> Questions => Set<Question>();
    public DbSet<QuizAttempt> QuizAttempts => Set<QuizAttempt>();
    public DbSet<QuizAnswer> QuizAnswers => Set<QuizAnswer>();

    // ── XP + Reward ──
    public DbSet<XpLedger> XpLedger => Set<XpLedger>();
    public DbSet<LevelReward> LevelRewards => Set<LevelReward>();
    public DbSet<UserLevelReward> UserLevelRewards => Set<UserLevelReward>();

    // ── Thông báo, phản hồi, AI, cấu hình, nhật ký ──
    public DbSet<Notification> Notifications => Set<Notification>();
    public DbSet<Feedback> Feedback => Set<Feedback>();
    public DbSet<AiModel> AiModels => Set<AiModel>();
    public DbSet<AiUsageLog> AiUsageLogs => Set<AiUsageLog>();
    public DbSet<AppSetting> AppSettings => Set<AppSetting>();
    public DbSet<SyncLog> SyncLogs => Set<SyncLog>();
    public DbSet<AuditLog> AuditLogs => Set<AuditLog>();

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

        // ── Chat (10_Co_So_Du_Lieu.md Mục 2, bảng 2–4) ──
        modelBuilder.Entity<Conversation>(e =>
        {
            e.ToTable("conversations");
            e.HasKey(x => x.ConversationId);
            e.HasOne<User>().WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
            e.Property(x => x.Title).HasMaxLength(200);
            e.Property(x => x.Subject).HasMaxLength(50);
            e.Property(x => x.IsFavorite).HasDefaultValue(false);
            e.Property(x => x.CreatedAt).HasDefaultValueSql("now()");
            e.Property(x => x.UpdatedAt).HasDefaultValueSql("now()");
            e.ConfigureSyncColumns();
            e.HasIndex(x => new { x.UserId, x.SyncSeq });
        });

        modelBuilder.Entity<Message>(e =>
        {
            e.ToTable("messages");
            e.HasKey(x => x.MessageId);
            e.HasOne<Conversation>().WithMany().HasForeignKey(x => x.ConversationId).OnDelete(DeleteBehavior.Cascade);
            e.Property(x => x.Sender).HasMaxLength(20);
            e.Property(x => x.ImageUrl).HasMaxLength(500);
            e.Property(x => x.Bookmark).HasDefaultValue(false);
            e.Property(x => x.RequestState).HasMaxLength(20);
            e.Property(x => x.CreatedAt).HasDefaultValueSql("now()");
            e.ConfigureSyncColumns();
            e.HasIndex(x => new { x.ConversationId, x.RequestId }).IsUnique();
        });

        modelBuilder.Entity<ConversationSummary>(e =>
        {
            e.ToTable("conversation_summary");
            e.HasKey(x => x.ConversationId);
            e.Property(x => x.ConversationId).ValueGeneratedNever();
            e.HasOne<Conversation>().WithOne().HasForeignKey<ConversationSummary>(x => x.ConversationId)
                .OnDelete(DeleteBehavior.Cascade);
            e.Property(x => x.UpdatedAt).HasDefaultValueSql("now()");
        });

        // ── Game (10_Co_So_Du_Lieu.md Mục 2, bảng 5–9) ──
        modelBuilder.Entity<Game>(e =>
        {
            e.ToTable("games");
            e.HasKey(x => x.GameId);
            e.HasOne<User>().WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
            // Xóa hội thoại vẫn giữ game (game PRACTICE mất liên kết)
            e.HasOne<Conversation>().WithMany().HasForeignKey(x => x.ConversationId).OnDelete(DeleteBehavior.SetNull);
            e.Property(x => x.GameMode).HasMaxLength(20);
            e.Property(x => x.Topic).HasMaxLength(255);
            e.Property(x => x.CreatedAt).HasDefaultValueSql("now()");
            e.ConfigureSyncColumns();
            e.HasIndex(x => new { x.UserId, x.SyncSeq });
        });

        modelBuilder.Entity<Quiz>(e =>
        {
            e.ToTable("quizzes");
            e.HasKey(x => x.QuizId);
            e.HasOne<Game>().WithMany().HasForeignKey(x => x.GameId).OnDelete(DeleteBehavior.Cascade);
            e.HasOne<User>().WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
            e.HasIndex(x => x.Uid).IsUnique();
            e.Property(x => x.Title).HasMaxLength(255);
            e.Property(x => x.TotalPoints).HasPrecision(7, 2);
            e.Property(x => x.DifficultyQuizzes).HasMaxLength(20);
            e.Property(x => x.CreatedAt).HasDefaultValueSql("now()");
        });

        modelBuilder.Entity<Question>(e =>
        {
            e.ToTable("questions");
            e.HasKey(x => x.QuestionId);
            e.HasOne<Quiz>().WithMany().HasForeignKey(x => x.QuizId).OnDelete(DeleteBehavior.Cascade);
            e.HasIndex(x => x.Uid).IsUnique();
            e.Property(x => x.QuestionType).HasMaxLength(30);
            e.Property(x => x.AcceptedAnswers).HasColumnType("jsonb").HasDefaultValueSql("'[]'::jsonb");
            e.Property(x => x.DifficultyQuestions).HasMaxLength(20);
            e.Property(x => x.Points).HasPrecision(5, 2);
        });

        modelBuilder.Entity<QuizAttempt>(e =>
        {
            e.ToTable("quiz_attempts");
            e.HasKey(x => x.AttemptId);
            e.HasOne<Quiz>().WithMany().HasForeignKey(x => x.QuizId).OnDelete(DeleteBehavior.Cascade);
            e.HasOne<User>().WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
            e.Property(x => x.Status).HasMaxLength(20);
            e.Property(x => x.Score).HasPrecision(7, 2);
            e.Property(x => x.IsXpRewarded).HasDefaultValue(false);
            e.ConfigureSyncColumns();
            e.HasIndex(x => new { x.UserId, x.RequestId }).IsUnique();
            e.HasIndex(x => new { x.UserId, x.SyncSeq });
        });

        modelBuilder.Entity<QuizAnswer>(e =>
        {
            e.ToTable("quiz_answers");
            e.HasKey(x => x.AnswerId);
            e.HasOne<QuizAttempt>().WithMany().HasForeignKey(x => x.AttemptId).OnDelete(DeleteBehavior.Cascade);
            e.HasOne<Question>().WithMany().HasForeignKey(x => x.QuestionId).OnDelete(DeleteBehavior.Cascade);
            e.Property(x => x.PointsEarned).HasPrecision(5, 2);
            e.Property(x => x.NeedRemember).HasDefaultValue(false);
        });

        // ── XP + Reward (10_Co_So_Du_Lieu.md Mục 2, bảng 10–12) ──
        modelBuilder.Entity<XpLedger>(e =>
        {
            e.ToTable("xp_ledger");
            e.HasKey(x => x.Id);
            e.HasOne<User>().WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
            e.Property(x => x.SourceType).HasMaxLength(20);
            e.Property(x => x.CreatedAt).HasDefaultValueSql("now()");
            e.ConfigureSyncColumns();
            e.HasIndex(x => new { x.UserId, x.SyncSeq });
        });

        modelBuilder.Entity<LevelReward>(e =>
        {
            e.ToTable("level_rewards");
            e.HasKey(x => x.RewardId);
            e.Property(x => x.RewardName).HasMaxLength(100);
            e.Property(x => x.RewardType).HasMaxLength(50);
            e.Property(x => x.RewardValue).HasMaxLength(255);
            e.Property(x => x.CreatedAt).HasDefaultValueSql("now()");
        });

        modelBuilder.Entity<UserLevelReward>(e =>
        {
            e.ToTable("user_level_rewards");
            e.HasKey(x => x.Id);
            e.HasOne<User>().WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
            // Reward đang có người nhận thì không xóa được khỏi danh mục
            e.HasOne<LevelReward>().WithMany().HasForeignKey(x => x.RewardId).OnDelete(DeleteBehavior.Restrict);
            e.Property(x => x.Status).HasMaxLength(20).HasDefaultValue("unclaimed");
            e.ConfigureSyncColumns();
            e.HasIndex(x => new { x.UserId, x.RewardId }).IsUnique();
            e.HasIndex(x => new { x.UserId, x.SyncSeq });
        });

        // ── Thông báo, phản hồi, AI, cấu hình, nhật ký (10_Co_So_Du_Lieu.md Mục 2, bảng 13–18) ──
        modelBuilder.Entity<Notification>(e =>
        {
            e.ToTable("notifications");
            e.HasKey(x => x.NotificationId);
            e.HasOne<User>().WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
            e.HasOne<User>().WithMany().HasForeignKey(x => x.CreatedByAdmin).OnDelete(DeleteBehavior.SetNull);
            e.Property(x => x.Type).HasMaxLength(30);
            e.Property(x => x.Title).HasMaxLength(150);
            e.Property(x => x.IsRead).HasDefaultValue(false);
            e.Property(x => x.Status).HasMaxLength(20).HasDefaultValue("sent");
            e.Property(x => x.CreatedAt).HasDefaultValueSql("now()");
            e.ConfigureSyncColumns();
            e.HasIndex(x => new { x.UserId, x.SyncSeq });
        });

        modelBuilder.Entity<Feedback>(e =>
        {
            e.ToTable("feedback");
            e.HasKey(x => x.Id);
            e.HasOne<User>().WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
            e.Property(x => x.Category).HasMaxLength(30);
            e.Property(x => x.Status).HasMaxLength(20).HasDefaultValue("new");
            e.Property(x => x.CreatedAt).HasDefaultValueSql("now()");
            e.Property(x => x.UpdatedAt).HasDefaultValueSql("now()");
            e.ConfigureSyncColumns();
            e.HasIndex(x => new { x.UserId, x.SyncSeq });
        });

        modelBuilder.Entity<AiModel>(e =>
        {
            e.ToTable("ai_models");
            e.HasKey(x => x.ModelId);
            e.Property(x => x.Provider).HasMaxLength(20);
            e.Property(x => x.Model).HasMaxLength(60);
            e.Property(x => x.BaseUrl).HasMaxLength(500);
            e.Property(x => x.ApiKey).HasDefaultValue("");
            // Tên tường minh: quy ước snake_case sinh "input_price_per1m"
            e.Property(x => x.InputPricePer1M).HasColumnName("input_price_per_1m").HasPrecision(10, 4).HasDefaultValue(0m);
            e.Property(x => x.OutputPricePer1M).HasColumnName("output_price_per_1m").HasPrecision(10, 4).HasDefaultValue(0m);
            e.HasIndex(x => new { x.Provider, x.Model }).IsUnique();
        });

        modelBuilder.Entity<AiUsageLog>(e =>
        {
            e.ToTable("ai_usage_logs");
            e.HasKey(x => x.Id);
            e.HasOne<User>().WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
            e.HasOne<AiModel>().WithMany().HasForeignKey(x => x.ModelId).OnDelete(DeleteBehavior.SetNull);
            e.Property(x => x.Feature).HasMaxLength(30);
            e.Property(x => x.Provider).HasMaxLength(20);
            e.Property(x => x.Model).HasMaxLength(60);
            e.Property(x => x.InputTokens).HasDefaultValue(0);
            e.Property(x => x.OutputTokens).HasDefaultValue(0);
            e.Property(x => x.CostUsd).HasPrecision(10, 5).HasDefaultValue(0m);
            e.Property(x => x.Status).HasMaxLength(20);
            e.Property(x => x.CreatedAt).HasDefaultValueSql("now()");
            e.ConfigureSyncColumns();
            e.HasIndex(x => new { x.UserId, x.SyncSeq });
        });

        modelBuilder.Entity<AppSetting>(e =>
        {
            e.ToTable("app_settings");
            e.HasKey(x => x.SettingKey);
            e.Property(x => x.SettingKey).HasMaxLength(100);
            e.Property(x => x.SettingValue).HasColumnType("jsonb");
            e.HasOne<User>().WithMany().HasForeignKey(x => x.UpdatedBy).OnDelete(DeleteBehavior.SetNull);
            e.Property(x => x.UpdatedAt).HasDefaultValueSql("now()");
        });

        modelBuilder.Entity<SyncLog>(e =>
        {
            e.ToTable("sync_logs");
            e.HasKey(x => x.Id);
            e.HasOne<User>().WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
            e.Property(x => x.Errors).HasColumnType("jsonb");
            e.Property(x => x.CreatedAt).HasDefaultValueSql("now()");
            e.HasIndex(x => new { x.UserId, x.CreatedAt });
        });
    }
}
