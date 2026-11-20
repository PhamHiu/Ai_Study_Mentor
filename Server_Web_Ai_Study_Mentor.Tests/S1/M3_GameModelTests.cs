using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

namespace Server_Web_Ai_Study_Mentor.Tests.S1;

/// <summary>S1-M3 — nhóm Game (10_Co_So_Du_Lieu.md Mục 2, bảng 5–9).</summary>
[Trait("Module", "S1-M3")]
public class M3_GameModelTests
{
    private static readonly IModel Model = ModelFactory.CreateDesignModel();
    private const string Tz = "timestamp with time zone";

    [Fact]
    [Trait("Task", "S1-M3-T1")]
    public void Game_DungSchema()
    {
        var e = ModelAssert.Entity<Game>(Model);
        ModelAssert.Table(e, "games");
        ModelAssert.PrimaryKey(e, "game_id");
        ModelAssert.ForeignKey(e, "user_id", "users", DeleteBehavior.Cascade);
        ModelAssert.Column(e, "conversation_id", "bigint", nullable: true);
        ModelAssert.ForeignKey(e, "conversation_id", "conversations", DeleteBehavior.SetNull); // xóa hội thoại vẫn giữ game
        ModelAssert.Column(e, "game_mode", "character varying(20)", nullable: false);
        ModelAssert.Column(e, "topic", "character varying(255)", nullable: true);
        ModelAssert.Column(e, "created_at", Tz, nullable: false, defaultSql: "now()");
        ModelAssert.SyncColumns(e);
        ModelAssert.Index(e, "user_id", "sync_seq");
    }

    [Fact]
    [Trait("Task", "S1-M3-T2")]
    public void Quiz_DungSchema()
    {
        var e = ModelAssert.Entity<Quiz>(Model);
        ModelAssert.Table(e, "quizzes");
        ModelAssert.PrimaryKey(e, "quiz_id");
        ModelAssert.ForeignKey(e, "game_id", "games", DeleteBehavior.Cascade);
        ModelAssert.ForeignKey(e, "user_id", "users", DeleteBehavior.Cascade);
        ModelAssert.Column(e, "uid", "uuid", nullable: false);
        ModelAssert.UniqueIndex(e, "uid");
        ModelAssert.Column(e, "title", "character varying(255)", nullable: true);
        ModelAssert.Column(e, "total_points", "numeric(7,2)", nullable: false);
        ModelAssert.Column(e, "time_limit_minutes", "integer", nullable: true);
        ModelAssert.Column(e, "difficulty_quizzes", "character varying(20)", nullable: false);
        ModelAssert.Column(e, "xp_reward", "integer", nullable: false);
        ModelAssert.Column(e, "created_at", Tz, nullable: false, defaultSql: "now()");
        ModelAssert.NoColumn(e, "sync_seq"); // chỉ uid, đi trong gói game
        ModelAssert.NoColumn(e, "is_deleted");
    }

    [Fact]
    [Trait("Task", "S1-M3-T3")]
    public void Question_DungSchema()
    {
        var e = ModelAssert.Entity<Question>(Model);
        ModelAssert.Table(e, "questions");
        ModelAssert.PrimaryKey(e, "question_id");
        ModelAssert.ForeignKey(e, "quiz_id", "quizzes", DeleteBehavior.Cascade);
        ModelAssert.Column(e, "uid", "uuid", nullable: false);
        ModelAssert.UniqueIndex(e, "uid");
        ModelAssert.Column(e, "question_text", "text", nullable: false);
        ModelAssert.Column(e, "question_type", "character varying(30)", nullable: false);
        foreach (var c in new[] { "option_a", "option_b", "option_c", "option_d" })
            ModelAssert.Column(e, c, "text", nullable: true);
        ModelAssert.Column(e, "correct_answer", "text", nullable: false);
        ModelAssert.Column(e, "accepted_answers", "jsonb", nullable: false, defaultSql: "'[]'::jsonb");
        ModelAssert.Column(e, "explanation", "text", nullable: true);
        ModelAssert.Column(e, "difficulty_questions", "character varying(20)", nullable: false);
        ModelAssert.Column(e, "points", "numeric(5,2)", nullable: false);
        ModelAssert.Column(e, "position", "integer", nullable: false);
        ModelAssert.NoColumn(e, "sync_seq");
    }

    [Fact]
    [Trait("Task", "S1-M3-T4")]
    public void QuizAttempt_DungSchema()
    {
        var e = ModelAssert.Entity<QuizAttempt>(Model);
        ModelAssert.Table(e, "quiz_attempts");
        ModelAssert.PrimaryKey(e, "attempt_id");
        ModelAssert.ForeignKey(e, "quiz_id", "quizzes", DeleteBehavior.Cascade);
        ModelAssert.ForeignKey(e, "user_id", "users", DeleteBehavior.Cascade);
        ModelAssert.Column(e, "status", "character varying(20)", nullable: false);
        ModelAssert.Column(e, "score", "numeric(7,2)", nullable: true);
        ModelAssert.Column(e, "is_xp_rewarded", "boolean", nullable: false, defaultValue: false);
        ModelAssert.Column(e, "request_id", "uuid", nullable: false);
        ModelAssert.Column(e, "started_at", Tz, nullable: false);
        ModelAssert.Column(e, "completed_at", Tz, nullable: true);
        ModelAssert.SyncColumns(e);
        ModelAssert.UniqueIndex(e, "user_id", "request_id");
        ModelAssert.Index(e, "user_id", "sync_seq");
        ModelAssert.NoColumn(e, "xp_earned"); // chỉ có ở app (10 Mục 3)
    }

    [Fact]
    [Trait("Task", "S1-M3-T5")]
    public void QuizAnswer_DungSchema()
    {
        var e = ModelAssert.Entity<QuizAnswer>(Model);
        ModelAssert.Table(e, "quiz_answers");
        ModelAssert.PrimaryKey(e, "answer_id");
        ModelAssert.ForeignKey(e, "attempt_id", "quiz_attempts", DeleteBehavior.Cascade);
        ModelAssert.ForeignKey(e, "question_id", "questions", DeleteBehavior.Cascade);
        ModelAssert.Column(e, "selected_answer", "text", nullable: true);
        ModelAssert.Column(e, "is_correct", "boolean", nullable: false);
        ModelAssert.Column(e, "points_earned", "numeric(5,2)", nullable: false);
        ModelAssert.Column(e, "need_remember", "boolean", nullable: false, defaultValue: false);
        ModelAssert.NoColumn(e, "uid");
        ModelAssert.NoColumn(e, "sync_seq");
    }
}
