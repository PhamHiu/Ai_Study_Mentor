using Microsoft.EntityFrameworkCore.Migrations;

namespace Server_Web_Ai_Study_Mentor.MentorDB.Migrations;

public partial class AddUsageKeyRef : Migration
{
    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.AddColumn<string>("key_ref", "ai_usage_logs", type: "character varying(16)", maxLength: 16, nullable: true);
        migrationBuilder.AddColumn<Guid>("quota_group", "ai_usage_logs", type: "uuid", nullable: true);
    }

    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropColumn("key_ref", "ai_usage_logs");
        migrationBuilder.DropColumn("quota_group", "ai_usage_logs");
    }
}
