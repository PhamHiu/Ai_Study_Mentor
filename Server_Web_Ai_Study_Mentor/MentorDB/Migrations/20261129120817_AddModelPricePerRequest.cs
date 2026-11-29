using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Server_Web_Ai_Study_Mentor.MentorDB.Migrations
{
    /// <inheritdoc />
    public partial class AddModelPricePerRequest : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<decimal>(
                name: "price_per_request",
                table: "ai_models",
                type: "numeric",
                nullable: false,
                defaultValue: 0m);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropColumn(
                name: "price_per_request",
                table: "ai_models");
        }
    }
}
