using Microsoft.AspNetCore.DataProtection;
using Hangfire;
using Hangfire.PostgreSql;
using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.Authentication.Cookies;
using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.DataProtection;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using Microsoft.IdentityModel.Protocols;
using Microsoft.IdentityModel.Protocols.OpenIdConnect;
using Server_Web_Ai_Study_Mentor.DTOs.Common;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Integrations;
using Server_Web_Ai_Study_Mentor.Interfaces.Integrations;
using Server_Web_Ai_Study_Mentor.Interfaces.Repositories;
using Server_Web_Ai_Study_Mentor.Jobs;
using Server_Web_Ai_Study_Mentor.Interfaces.Services;
using Server_Web_Ai_Study_Mentor.MentorDB;
using Server_Web_Ai_Study_Mentor.Repositories;
using Server_Web_Ai_Study_Mentor.Interfaces.Sync;
using Server_Web_Ai_Study_Mentor.Services;
using Server_Web_Ai_Study_Mentor.Services.Ai;
using Server_Web_Ai_Study_Mentor.Services.Sync;
using Server_Web_Ai_Study_Mentor.Services.Sync.Handlers;

namespace Server_Web_Ai_Study_Mentor
{
    public class Program
    {
        public static void Main(string[] args)
        {
            var builder = WebApplication.CreateBuilder(args);
            if (builder.Environment.IsDevelopment() &&
                builder.Configuration["DataProtection:KeyDirectory"] is { Length: > 0 } keyDirectory)
            {
                var protection = builder.Services.AddDataProtection()
                    .PersistKeysToFileSystem(Directory.CreateDirectory(keyDirectory));
                if (OperatingSystem.IsWindows()) protection.ProtectKeysWithDpapi();
            }

            // ===== DbContext (PostgreSQL Supabase, cột snake_case) =====
            builder.Services.AddDbContext<MentorDbContext>(options =>
                options.UseNpgsql(builder.Configuration.GetConnectionString("SupabaseDb"))
                       .UseSnakeCaseNamingConvention());

            // ===== MVC + API =====
            builder.Services.AddControllersWithViews()
                .ConfigureApiBehaviorOptions(o => o.InvalidModelStateResponseFactory = ctx =>
                    new BadRequestObjectResult(ApiResponse<object>.Fail(
                        "Dữ liệu không hợp lệ", AppConstants.ErrorCodes.Validation)));
            builder.Services.AddExceptionHandler<ApiExceptionHandler>();

            // ===== Rate limit /sync/* (D7d) + nén response (D9) — 11 Mục 3.8, 3.10 =====
            builder.Services.AddSyncRateLimiter();
            builder.Services.AddResponseCompression(o => o.EnableForHttps = true);

            // ===== Xác thực (05 Mục 8) =====
            // App: JWT Supabase, kiểm chữ ký bằng JWKS. Admin: Cookie do LoginController cấp.
            var supabaseAuthUrl = $"{builder.Configuration["Supabase:Url"]?.TrimEnd('/')}/auth/v1";
            builder.Services
                .AddAuthentication(CookieAuthenticationDefaults.AuthenticationScheme)
                .AddCookie(o =>
                {
                    o.LoginPath = "/Login";
                    o.LogoutPath = "/Login/Logout";
                    o.AccessDeniedPath = "/Login";
                    o.ExpireTimeSpan = TimeSpan.FromHours(8);
                    o.SlidingExpiration = true;
                    o.Cookie.HttpOnly = true;
                    o.Cookie.SameSite = SameSiteMode.Lax;
                })
                .AddJwtBearer(o =>
                {
                    o.MapInboundClaims = false; // giữ nguyên "sub"
                    o.ConfigurationManager = new ConfigurationManager<OpenIdConnectConfiguration>(
                        $"{supabaseAuthUrl}/.well-known/jwks.json",
                        new SupabaseJwksRetriever(),
                        new HttpDocumentRetriever { RequireHttps = true });
                    o.TokenValidationParameters.ValidIssuer = supabaseAuthUrl;
                    o.TokenValidationParameters.ValidAudience = "authenticated";
                });
            builder.Services.AddScoped<IClaimsTransformation, UserClaimsTransformation>();

            // ===== Phân quyền =====
            builder.Services.AddAuthorizationBuilder()
                .AddPolicy(AppConstants.Policies.Student, p => p
                    .AddAuthenticationSchemes(JwtBearerDefaults.AuthenticationScheme)
                    .RequireAuthenticatedUser()
                    .RequireClaim(AppConstants.Claims.UserId)
                    .RequireClaim(AppConstants.Claims.Status, AppConstants.UserStatus.Active))
                // Web Admin: Cookie do LoginController cấp, role admin (05 Mục 8)
                .AddPolicy(AppConstants.Policies.Admin, p => p
                    .AddAuthenticationSchemes(CookieAuthenticationDefaults.AuthenticationScheme)
                    .RequireAuthenticatedUser()
                    .RequireRole(AppConstants.Roles.Admin)
                    .RequireClaim(AppConstants.Claims.Status, AppConstants.UserStatus.Active));
            builder.Services.AddSingleton<IAuthorizationMiddlewareResultHandler, ApiAuthorizationResultHandler>();

            // ===== Repository =====
            builder.Services.AddScoped<IUnitOfWork, UnitOfWork>();
            builder.Services.AddScoped<IUserRepository, UserRepository>();
            builder.Services.AddScoped<ISettingRepository, SettingRepository>();
            builder.Services.AddScoped<ISyncStatsRepository, SyncStatsRepository>();
            builder.Services.AddScoped(typeof(ISyncRowRepository<>), typeof(SyncRowRepository<>));
            builder.Services.AddScoped<ISyncLogRepository, SyncLogRepository>();
            builder.Services.AddScoped<IConversationRepository, ConversationRepository>();
            builder.Services.AddScoped<IGameRepository, GameRepository>();
            builder.Services.AddScoped<IUserRewardRepository, UserRewardRepository>();
            builder.Services.AddScoped<ILeaderboardRepository, LeaderboardRepository>();

            // ===== Service =====
            builder.Services.AddScoped<IAuthService, AuthService>();
            builder.Services.AddScoped<IAccountService, AccountService>();
            builder.Services.AddScoped<ISettingService, SettingService>();
            builder.Services.AddScoped<ISyncService, SyncService>();
            builder.Services.AddScoped<IGamificationService, GamificationService>();
            builder.Services.AddSingleton(TimeProvider.System); // GamificationService: tuần hiện tại (test thay giờ cố định)

            // ===== Đồng bộ: 1 handler / loại dữ liệu (11 Mục 2.7) — thêm loại mới = thêm 1 dòng =====
            builder.Services.AddScoped<ISyncHandler, ProfileSyncHandler>();
            builder.Services.AddScoped<ISyncHandler, ConversationSyncHandler>();
            builder.Services.AddScoped<ISyncHandler, MessageSyncHandler>();
            builder.Services.AddScoped<ISyncHandler, GameSyncHandler>();
            builder.Services.AddScoped<ISyncHandler, AttemptSyncHandler>();
            builder.Services.AddScoped<ISyncHandler, XpSyncHandler>();
            builder.Services.AddScoped<ISyncHandler, AiUsageSyncHandler>();
            builder.Services.AddScoped<ISyncHandler, UserRewardSyncHandler>();
            builder.Services.AddScoped<ISyncHandler, NotificationSyncHandler>();
            builder.Services.AddScoped<ISyncHandler, FeedbackSyncHandler>();

            // ===== Admin đăng nhập + Thông báo (05 giai đoạn 3, 8) =====
            builder.Services.AddHttpClient<IAuthProvider, SupabaseAuthClient>();
            builder.Services.AddSingleton<IPushSender, FcmPushSender>(); // khởi tạo Firebase 1 lần
            builder.Services.AddScoped<INotificationRepository, NotificationRepository>();
            builder.Services.AddScoped<INotificationService, NotificationService>();

            // ===== AI qua server (document/project_structure/12): khóa AI mã hóa bằng Data Protection, chỉ server cầm =====
            // DataProtection:KeysPath (tùy chọn) = thư mục giữ bộ khóa giải mã ai_models.api_key — mất thư mục ⇒ Admin nhập lại khóa AI.
            var dataProtection = builder.Services.AddDataProtection().SetApplicationName("AiStudyMentor");
            if (builder.Configuration["DataProtection:KeysPath"] is { Length: > 0 } keysPath)
                dataProtection.PersistKeysToFileSystem(new DirectoryInfo(keysPath));
            builder.Services.AddSingleton<AiKeyProtector>();
            builder.Services.AddSingleton<AiProviderHealth>();
            builder.Services.AddHttpClient<IAiClient, OpenAiCompatibleClient>(c => c.Timeout = Timeout.InfiniteTimeSpan);
            builder.Services.AddScoped<IAiUsageRepository, AiUsageRepository>();
            builder.Services.AddScoped<IAiProxyService, AiProxyService>();
            builder.Services.AddScoped<IAiConfigService, AiConfigService>();   // Web Admin /AiConfig

            // ===== Hangfire: lưu job trong PostgreSQL (schema "hangfire"). Chưa có chuỗi kết nối ⇒ không bật =====
            var dbConnection = builder.Configuration.GetConnectionString("SupabaseDb");
            var hangfireEnabled = !string.IsNullOrWhiteSpace(dbConnection)
                && builder.Configuration.GetValue("Hangfire:Enabled", true);
            if (hangfireEnabled)
            {
                builder.Services.AddHangfire(c => c
                    .SetDataCompatibilityLevel(CompatibilityLevel.Version_180)
                    .UseSimpleAssemblyNameTypeSerializer()
                    .UseRecommendedSerializerSettings()
                    .UsePostgreSqlStorage(o => o.UseNpgsqlConnection(dbConnection)));
                builder.Services.AddHangfireServer();
            }

            var app = builder.Build();

            if (!app.Environment.IsDevelopment())
            {
                app.UseExceptionHandler("/Home/Error");
                app.UseHsts();
            }
            else
            {
                // Dev: trang Web vẫn dùng trang lỗi chi tiết; /api/* vẫn trả JSON ApiResponse.
                app.UseWhen(c => c.Request.Path.StartsWithSegments("/api"), b => b.UseExceptionHandler("/Home/Error"));
            }

            app.UseResponseCompression();
            app.UseHttpsRedirection();
            app.UseRouting();

            app.UseAuthentication();
            app.UseRateLimiter(); // sau xác thực: phân nhóm theo claim user_id
            app.UseAuthorization();

            app.MapStaticAssets();
            // Route mặc định vào trang đăng nhập Admin (05 Mục 6)
            app.MapControllerRoute(
                name: "default",
                pattern: "{controller=Login}/{action=Index}/{id?}")
                .WithStaticAssets();

            if (hangfireEnabled)
            {
                // Bảng điều khiển /hangfire chỉ cho Admin (SDD — Tác vụ định kỳ)
                app.MapHangfireDashboard("/hangfire", new DashboardOptions { Authorization = [], DashboardTitle = "AI Study Mentor · Jobs" })
                   .RequireAuthorization(AppConstants.Policies.Admin);
                app.Services.GetRequiredService<IRecurringJobManager>()
                   .AddOrUpdate<NotificationJob>(NotificationJob.Id, j => j.RunAsync(CancellationToken.None), Cron.Minutely());
            }

            app.Run();
        }
    }
}
