using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

namespace Server_Web_Ai_Study_Mentor.Tests.S1;

/// <summary>S1-M2 — nhóm Chat (10_Co_So_Du_Lieu.md Mục 2, bảng 2–4).</summary>
[Trait("Module", "S1-M2")]
public class M2_ChatModelTests
{
    private static readonly IModel Model = ModelFactory.CreateDesignModel();
    private const string Tz = "timestamp with time zone";

    [Fact]
    [Trait("Task", "S1-M2-T1")]
    public void Conversation_DungSchema()
    {
        var e = ModelAssert.Entity<Conversation>(Model);
        ModelAssert.Table(e, "conversations");
        ModelAssert.PrimaryKey(e, "conversation_id");
        ModelAssert.Column(e, "user_id", "bigint", nullable: false);
        ModelAssert.ForeignKey(e, "user_id", "users", DeleteBehavior.Cascade);
        ModelAssert.Column(e, "title", "character varying(200)", nullable: true);
        ModelAssert.Column(e, "subject", "character varying(50)", nullable: true);
        ModelAssert.Column(e, "is_favorite", "boolean", nullable: false, defaultValue: false);
        ModelAssert.Column(e, "created_at", Tz, nullable: false, defaultSql: "now()");
        ModelAssert.Column(e, "updated_at", Tz, nullable: false, defaultSql: "now()");
        ModelAssert.SyncColumns(e);
        ModelAssert.Index(e, "user_id", "sync_seq");
    }

    [Fact]
    [Trait("Task", "S1-M2-T2")]
    public void Message_DungSchema()
    {
        var e = ModelAssert.Entity<Message>(Model);
        ModelAssert.Table(e, "messages");
        ModelAssert.PrimaryKey(e, "message_id");
        ModelAssert.Column(e, "conversation_id", "bigint", nullable: false);
        ModelAssert.ForeignKey(e, "conversation_id", "conversations", DeleteBehavior.Cascade);
        ModelAssert.Column(e, "sender", "character varying(20)", nullable: false);
        ModelAssert.Column(e, "content", "text", nullable: false);
        ModelAssert.Column(e, "image_url", "character varying(500)", nullable: true);
        ModelAssert.Column(e, "bookmark", "boolean", nullable: false, defaultValue: false);
        ModelAssert.Column(e, "request_id", "uuid", nullable: true);
        ModelAssert.Column(e, "request_state", "character varying(20)", nullable: true);
        ModelAssert.Column(e, "created_at", Tz, nullable: false, defaultSql: "now()");
        ModelAssert.SyncColumns(e);
        ModelAssert.UniqueIndex(e, "conversation_id", "request_id");
        ModelAssert.NoColumn(e, "user_id"); // S0.3 #8: lọc theo user qua conversations
    }

    [Fact]
    [Trait("Task", "S1-M2-T3")]
    public void ConversationSummary_DungSchema()
    {
        var e = ModelAssert.Entity<ConversationSummary>(Model);
        ModelAssert.Table(e, "conversation_summary");
        ModelAssert.PrimaryKey(e, "conversation_id");
        Assert.Equal(ValueGenerated.Never, ModelAssert.Property(e, "conversation_id").ValueGenerated);
        ModelAssert.ForeignKey(e, "conversation_id", "conversations", DeleteBehavior.Cascade);
        Assert.True(e.GetForeignKeys().Single().IsUnique); // 1–1 với conversations
        ModelAssert.Column(e, "summary", "text", nullable: false);
        ModelAssert.Column(e, "updated_at", Tz, nullable: false, defaultSql: "now()");
        ModelAssert.NoColumn(e, "uid");
        ModelAssert.NoColumn(e, "sync_seq");
    }
}
