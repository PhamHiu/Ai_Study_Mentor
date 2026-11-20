using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;
using Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

namespace Server_Web_Ai_Study_Mentor.Tests.S1;

/// <summary>S1-M4 — nhóm XP + Reward (10_Co_So_Du_Lieu.md Mục 2, bảng 10–12).</summary>
[Trait("Module", "S1-M4")]
public class M4_XpRewardModelTests
{
    private static readonly IModel Model = ModelFactory.CreateDesignModel();
    private const string Tz = "timestamp with time zone";

    [Fact]
    [Trait("Task", "S1-M4-T1")]
    public void XpLedger_DungSchema()
    {
        var e = ModelAssert.Entity<XpLedger>(Model);
        ModelAssert.Table(e, "xp_ledger");
        ModelAssert.PrimaryKey(e, "id");
        ModelAssert.ForeignKey(e, "user_id", "users", DeleteBehavior.Cascade);
        ModelAssert.Column(e, "source_type", "character varying(20)", nullable: false);
        ModelAssert.Column(e, "source_ref_uid", "uuid", nullable: false); // theo 10, không theo ERD (source_ref_id)
        Assert.DoesNotContain(e.GetForeignKeys(), f => f.Properties.Any(p => p.GetColumnName() == "source_ref_uid"));
        ModelAssert.Column(e, "xp_amount", "integer", nullable: false);
        ModelAssert.Column(e, "created_at", Tz, nullable: false, defaultSql: "now()");
        ModelAssert.SyncColumns(e);
        ModelAssert.Index(e, "user_id", "sync_seq");
    }

    [Fact]
    [Trait("Task", "S1-M4-T2")]
    public void LevelReward_DungSchema()
    {
        var e = ModelAssert.Entity<LevelReward>(Model);
        ModelAssert.Table(e, "level_rewards");
        ModelAssert.PrimaryKey(e, "reward_id");
        ModelAssert.Column(e, "level_required", "integer", nullable: false);
        ModelAssert.Column(e, "reward_name", "character varying(100)", nullable: false);
        ModelAssert.Column(e, "description", "text", nullable: true);
        ModelAssert.Column(e, "reward_type", "character varying(50)", nullable: false);
        ModelAssert.Column(e, "reward_value", "character varying(255)", nullable: false);
        ModelAssert.Column(e, "quantity_remaining", "integer", nullable: true);
        ModelAssert.Column(e, "created_at", Tz, nullable: false, defaultSql: "now()");
        ModelAssert.NoColumn(e, "uid");
        ModelAssert.NoColumn(e, "sync_seq");
    }

    [Fact]
    [Trait("Task", "S1-M4-T3")]
    public void UserLevelReward_DungSchema()
    {
        var e = ModelAssert.Entity<UserLevelReward>(Model);
        ModelAssert.Table(e, "user_level_rewards");
        ModelAssert.PrimaryKey(e, "id");
        ModelAssert.ForeignKey(e, "user_id", "users", DeleteBehavior.Cascade);
        ModelAssert.ForeignKey(e, "reward_id", "level_rewards", DeleteBehavior.Restrict);
        ModelAssert.Column(e, "status", "character varying(20)", nullable: false, defaultValue: "unclaimed");
        ModelAssert.Column(e, "unlocked_at", Tz, nullable: false);
        ModelAssert.Column(e, "claimed_at", Tz, nullable: true);
        ModelAssert.SyncColumns(e);
        ModelAssert.UniqueIndex(e, "user_id", "reward_id");
        ModelAssert.Index(e, "user_id", "sync_seq");
    }
}
