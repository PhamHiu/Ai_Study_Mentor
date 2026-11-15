using Microsoft.EntityFrameworkCore;
using Server_Web_Ai_Study_Mentor.MentorDB;

namespace Server_Web_Ai_Study_Mentor
{
    public class Program
    {
        public static void Main(string[] args)
        {
            var builder = WebApplication.CreateBuilder(args);

            // ===== DbContext (PostgreSQL Supabase, cột snake_case) =====
            builder.Services.AddDbContext<MentorDbContext>(options =>
                options.UseNpgsql(builder.Configuration.GetConnectionString("SupabaseDb"))
                       .UseSnakeCaseNamingConvention());

            // ===== MVC + API =====
            builder.Services.AddControllersWithViews();

            // ===== TODO: Auth (JwtBearer + Cookie), Policy, Repository, Service, Hangfire, FCM =====

            var app = builder.Build();

            if (!app.Environment.IsDevelopment())
            {
                app.UseExceptionHandler("/Home/Error");
                app.UseHsts();
            }

            app.UseHttpsRedirection();
            app.UseRouting();

            app.UseAuthentication();
            app.UseAuthorization();

            app.MapStaticAssets();
            app.MapControllerRoute(
                name: "default",
                pattern: "{controller=Home}/{action=Index}/{id?}")
                .WithStaticAssets();

            app.Run();
        }
    }
}
