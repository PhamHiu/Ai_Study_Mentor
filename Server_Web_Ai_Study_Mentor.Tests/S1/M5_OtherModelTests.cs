using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

namespace Server_Web_Ai_Study_Mentor.Tests.S1;

/// <summary>S1-M5 — các bảng còn lại (10_Co_So_Du_Lieu.md Mục 2, bảng 13–18) + kiểm tổng 18 bảng.</summary>
[Trait("Module", "S1-M5")]
public class M5_OtherModelTests
{
    private static readonly IModel Model = ModelFactory.CreateDesignModel();
    private const string Tz = "timestamp with time zone";

    [Fact]
    [Trait("Task", "S1-M5-T1")]
    public void Notification_DungSchema()
    {
        var e = ModelAssert.Entity<Notification>(Model);
        ModelAssert.Table(e, "notifications");
        ModelAssert.PrimaryKey(e, "notification_id");
        ModelAssert.ForeignKey(e, "user_id", "users", DeleteBehavior.Cascade);
        ModelAssert.Column(e, "created_by_admin", "bigint", nullable: true);
        ModelAssert.ForeignKey(e, "created_by_admin", "users", DeleteBehavior.SetNull);
        ModelAssert.Column(e, "type", "character varying(30)", nullable: false);
        ModelAssert.Column(e, "title", "character varying(150)", nullable: false);
        ModelAssert.Column(e, "body", "text", nullable: false);
        ModelAssert.Column(e, "is_read", "boolean", nullable: false, defaultValue: false);
        ModelAssert.Column(e, "status", "character varying(20)", nullable: false, defaultValue: "sent");
        ModelAssert.Column(e, "scheduled_at", Tz, nullable: true);
        ModelAssert.Column(e, "sent_at", Tz, nullable: true);
        ModelAssert.Column(e, "created_at", Tz, nullable: false, defaultSql: "now()");
        ModelAssert.SyncColumns(e);
        ModelAssert.Index(e, "user_id", "sync_seq");
    }

    [Fact]
    [Trait("Task", "S1-M5-T2")]
    public void Feedback_DungSchema()
    {
        var e = ModelAssert.Entity<Feedback>(Model);
        ModelAssert.Table(e, "feedback");
        ModelAssert.PrimaryKey(e, "id");
        ModelAssert.ForeignKey(e, "user_id", "users", DeleteBehavior.Cascade);
        ModelAssert.Column(e, "category", "character varying(30)", nullable: false);
        ModelAssert.Column(e, "content", "text", nullable: false);
        ModelAssert.Column(e, "status", "character varying(20)", nullable: false, defaultValue: "new");
        ModelAssert.Column(e, "admin_note", "text", nullable: true);
        ModelAssert.Column(e, "created_at", Tz, nullable: false, defaultSql: "now()");
        ModelAssert.Column(e, "updated_at", Tz, nullable: false, defaultSql: "now()");
        ModelAssert.SyncColumns(e);
        ModelAssert.Index(e, "user_id", "sync_seq");
    }

    [Fact]
    [Trait("Task", "S1-M5-T3")]
    public void AiModel_DungSchema()
    {
        var e = ModelAssert.Entity<AiModel>(Model);
        ModelAssert.Table(e, "ai_models");
        ModelAssert.PrimaryKey(e, "model_id");
        ModelAssert.Column(e, "provider", "character varying(20)", nullable: false);
        ModelAssert.Column(e, "model", "character varying(60)", nullable: false);
        ModelAssert.Column(e, "base_url", "character varying(500)", nullable: false);
        ModelAssert.Column(e, "api_key", "text", nullable: false, defaultValue: "");
        // Quy ước snake_case sẽ sinh "input_price_per1m" ⇒ phải đặt tên tường minh
        ModelAssert.Column(e, "input_price_per_1m", "numeric(10,4)", nullable: false, defaultValue: 0m);
        ModelAssert.Column(e, "output_price_per_1m", "numeric(10,4)", nullable: false, defaultValue: 0m);
        ModelAssert.UniqueIndex(e, "provider", "model");
        ModelAssert.NoColumn(e, "sync_seq");
    }

    [Fact]
    [Trait("Task", "S1-M5-T4")]
    public void AiUsageLog_DungSchema()
    {
        var e = ModelAssert.Entity<AiUsageLog>(Model);
        ModelAssert.Table(e, "ai_usage_logs");
        ModelAssert.PrimaryKey(e, "id");
        ModelAssert.ForeignKey(e, "user_id", "users", DeleteBehavior.Cascade);
        ModelAssert.Column(e, "model_id", "bigint", nullable: true);
        ModelAssert.ForeignKey(e, "model_id", "ai_models", DeleteBehavior.SetNull);
        ModelAssert.Column(e, "feature", "character varying(30)", nullable: false);
        ModelAssert.Column(e, "provider", "character varying(20)", nullable: false);
        ModelAssert.Column(e, "model", "character varying(60)", nullable: false);
        ModelAssert.Column(e, "input_tokens", "integer", nullable: false, defaultValue: 0);
        ModelAssert.Column(e, "output_tokens", "integer", nullable: false, defaultValue: 0);
        ModelAssert.Column(e, "cost_usd", "numeric(10,5)", nullable: false, defaultValue: 0m);
        ModelAssert.Column(e, "status", "character varying(20)", nullable: false);
        ModelAssert.Column(e, "error_message", "text", nullable: true);
        ModelAssert.Column(e, "created_at", Tz, nullable: false, defaultSql: "now()");
        ModelAssert.SyncColumns(e);
        ModelAssert.Index(e, "user_id", "sync_seq");
    }

    [Fact]
    [Trait("Task", "S1-M5-T5")]
    public void AppSetting_DungSchema()
    {
        var e = ModelAssert.Entity<AppSetting>(Model);
        ModelAssert.Table(e, "app_settings");
        ModelAssert.PrimaryKey(e, "setting_key");
        ModelAssert.Column(e, "setting_key", "character varying(100)", nullable: false);
        ModelAssert.Column(e, "setting_value", "jsonb", nullable: false);
        ModelAssert.Column(e, "description", "text", nullable: true);
        ModelAssert.Column(e, "updated_by", "bigint", nullable: true);
        ModelAssert.ForeignKey(e, "updated_by", "users", DeleteBehavior.SetNull);
        ModelAssert.Column(e, "updated_at", Tz, nullable: false, defaultSql: "now()");
    }

    [Fact]
    [Trait("Task", "S1-M5-T6")]
    public void SyncLog_DungSchema()
    {
        var e = ModelAssert.Entity<SyncLog>(Model);
        ModelAssert.Table(e, "sync_logs");
        ModelAssert.PrimaryKey(e, "id");
        ModelAssert.ForeignKey(e, "user_id", "users", DeleteBehavior.Cascade);
        foreach (var c in new[] { "item_count", "applied_count", "ignored_count", "retry_count", "rejected_count", "http_status", "duration_ms" })
            ModelAssert.Column(e, c, "integer", nullable: false);
        ModelAssert.Column(e, "errors", "jsonb", nullable: true);
        ModelAssert.Column(e, "created_at", Tz, nullable: false, defaultSql: "now()");
        ModelAssert.Index(e, "user_id", "created_at");
        ModelAssert.NoColumn(e, "sync_seq");
    }

    [Fact]
    [Trait("Task", "S1-M5-T7")]
    public void Model_Co19Bang()
    {
        string[] expected =
        [
            "users", "conversations", "messages", "conversation_summary", "games", "quizzes", "questions",
            "quiz_attempts", "quiz_answers", "xp_ledger", "level_rewards", "user_level_rewards", "notifications",
            "ai_usage_logs", "feedback", "app_settings", "ai_models", "sync_logs", "audit_logs"
        ];
        Assert.Equal(expected.Order(), Model.GetEntityTypes().Select(t => t.GetTableName()!).Order());
    }

    [Fact]
    [Trait("Task", "S1-M5-T7")]
    public void MoiEntityDongBo_ImplementISyncRow() // dời từ M1: đúng 9 bảng đồng bộ (+5 cột)
    {
        Type[] expected =
        [
            typeof(Conversation), typeof(Message), typeof(Game), typeof(QuizAttempt), typeof(XpLedger),
            typeof(UserLevelReward), typeof(Notification), typeof(AiUsageLog), typeof(Feedback)
        ];
        var actual = Model.GetEntityTypes().Select(t => t.ClrType).Where(typeof(ISyncRow).IsAssignableFrom);
        Assert.Equal(expected.Select(t => t.Name).Order(), actual.Select(t => t.Name).Order());
    }
}
