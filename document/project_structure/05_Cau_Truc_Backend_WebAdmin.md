# CẤU TRÚC SERVER (BACKEND + WEB ADMIN) — AI STUDY MENTOR

| | |
|---|---|
| **Phạm vi** | Web API cho Android + Web Admin (ASP.NET Core MVC) — **1 project** `AIStudyMentor` |
| **Chuẩn đối chiếu** | `06_Cau_Truc_Android_MVVM.md` (kiến trúc **App-first**: app gọi AI trực tiếp, mọi dữ liệu ghi Room trước rồi mới đồng bộ; server nhận backup và cấp cấu hình) |
| **Công nghệ** | ASP.NET Core .NET 10 · EF Core 10 + Npgsql · Supabase (PostgreSQL, Auth) · FCM · Hangfire · CoreUI + Chart.js |
| **Bản trước** | `_backup/05_Cau_Truc_Backend_WebAdmin_v1.md` (server xử lý nghiệp vụ và gọi AI). Code mẫu khung chung trong đó vẫn dùng được: `ApiResponse`, `AppException`, `ApiExceptionHandler`, `UserClaimsTransformation`, `LoginController`, `Program.cs` · `_backup/05_…_v2_api_cu.md` (11 API pull / push / status, chặn trùng bằng `sync_requests`) |
| **API (v3)** | **5 endpoint**: `GET /config` · `POST /sync/push` · `GET /sync/pull` · `PUT /me/fcm-token` · `GET /leaderboard`. Bản ghi định danh bằng `uid`, gửi lại không sai, không mất dữ liệu (Mục 5) |
| **⚠️ Đồng bộ (QUAN TRỌNG)** | Thiết kế + giải pháp đồng bộ (10 tiêu chí, D1–D9): **`11_Dong_Bo_Du_Lieu.md`** — đọc trước khi viết bất kỳ phần nào của đồng bộ; Mục 5.10 chỉ cần đọc mục nào theo từng việc |

---

## 1. Vai trò của server

```
Android App ──► DeepSeek / ChatGPT · Supabase Auth · Supabase Storage      (gọi TRỰC TIẾP, không qua server)

Android App ──► /api/v1/*  (JWT Supabase) ─┐
                                           ├─► AIStudyMentor (.NET 10) ─► PostgreSQL (Supabase)
Web Admin   ──► /Login, /Dashboard, …      ─┘        ├─► Supabase Auth  (Admin đăng nhập)
Hangfire    ──► thông báo hẹn giờ, nhắc ôn           └─► FCM            (gửi push)
```

| Server **làm** | Server **không làm** (đã chuyển về app) |
|---|---|
| **1. Xác thực + phân quyền**: kiểm tra JWT Supabase của app, Cookie của Admin, chặn tài khoản bị khóa | Gọi AI, dựng prompt, kiểm tra quota |
| **2. Kho backup**: nhận dữ liệu app đẩy lên (`POST /sync/push`), lưu PostgreSQL; trả lại khi app khôi phục hoặc khi có dữ liệu mới cho app (`GET /sync/pull`) | Chấm bài, tính XP / level, mở reward |
| **3. Cấp cấu hình**: `GET /config` — app tải mỗi lần đăng nhập và kiểm tra lại mỗi lượt đồng bộ | Upload tệp, kiểm tra câu hỏi trùng, tìm kiếm lịch sử, tính tiến độ |
| Đi kèm: bảng xếp hạng, Web Admin, thông báo — đều **đọc từ dữ liệu đã backup** | Sinh `id` cho dữ liệu của app (app tự sinh `uid`) |

---

## 2. Luồng và luật

```
Request ─► Controllers/Api (JSON) ─┐
Request ─► Controllers/Web (View) ─┼─► Services ─┬─► Repositories ─► MentorDbContext ─► PostgreSQL
Hangfire ─► Jobs ──────────────────┘             └─► Integrations ─► Supabase Auth, FCM
```

| # | Luật |
|---|---|
| L1 | Controller chỉ gọi Service (qua interface) |
| L2 | Chỉ Repository dùng `MentorDbContext`; Repository không gọi `SaveChanges` — Service gọi `IUnitOfWork.SaveChangesAsync()` |
| L3 | Chỉ Integration gọi dịch vụ ngoài, và chỉ được gọi từ Service |
| L4 | Không trả Entity ra ngoài: API trả DTO bọc trong `ApiResponse`, View nhận ViewModel |
| L5 | Service không gọi Service khác, trừ `SettingService` và `NotificationService` |
| L6 | Mọi truy vấn của API đều lọc theo `CurrentUserId` — user chỉ đọc / ghi dữ liệu của chính mình |
| L7 | Mọi lệnh **ghi** vào dữ liệu của 1 user (push của app, Admin sửa phản hồi, gửi thông báo) chạy trong `unitOfWork.ExecuteForUserAsync(userId, …)` — transaction + khóa theo user (Mục 5.6) |

---

## 3. Cây thư mục

Tổ chức thư mục **giữ nguyên**. *(MỚI)* = file thêm; phần ghi chú cuối cây liệt kê file đã bỏ.

```
AIStudyMentor/
├── AIStudyMentor.slnx · AIStudyMentor.csproj
├── AIStudyMentor.http                     # File test API
├── Program.cs                             # DbContext · DI · Auth · Hangfire · route
├── appsettings.json · appsettings.Development.json      # KHÔNG chứa secret
├── Properties/launchSettings.json
│
├── Controllers/
│   ├── Api/                               # ===== API cho Android — 4 controller, 5 endpoint (Mục 5) =====
│   │   ├── ApiBaseController.cs           # [ApiController] [Authorize(Policy="Student")] + CurrentUserId
│   │   ├── ConfigApiController.cs         # GET /config — cấu hình + danh mục reward
│   │   ├── SyncApiController.cs           # POST /sync/push (backup) · GET /sync/pull (khôi phục) — cổng DUY NHẤT
│   │   │                                    cho dữ liệu của user
│   │   ├── AccountApiController.cs        # PUT /me/fcm-token
│   │   └── LeaderboardApiController.cs    # GET /leaderboard — chỉ đọc, app không lưu
│   │
│   └── Web/                               # ===== Web Admin — trả View (giữ nguyên) =====
│       ├── AdminBaseController.cs         # [Authorize(Policy="Admin")] [AutoValidateAntiforgeryToken]
│       ├── HomeController.cs · LoginController.cs
│       ├── DashboardController.cs         # ADM01
│       ├── UserController.cs              # ADM02
│       ├── AiUsageController.cs           # ADM03.01–03.04
│       ├── SettingController.cs           # ADM03.03, ADM03.05 (+ prompt, model AI theo vị trí, bảng ai_models)
│       ├── NotificationController.cs      # ADM04.01–04.05
│       ├── FeedbackController.cs          # ADM04.06–04.11
│       └── ReportController.cs            # ADM05
│
├── DTOs/                                  # Tên và field GIỐNG HỆT DTO của app (camelCase khi ra JSON)
│   ├── Common/        ApiResponse.cs
│   ├── Config/        AppConfigDto.cs · LevelRewardDto.cs
│   ├── Sync/          Khung push / pull: SyncPushRequestDto.cs · SyncChangeDto.cs
│   │                  SyncPushResultDto.cs · SyncChangeResultDto.cs · SyncPullResponseDto.cs · SyncItemDto.cs
│   ├── Records/       `data` của 10 loại đồng bộ (Mục 5.3): ProfileDto · ConversationDto · MessageDto
│   │                  GameBundleDto (QuizDto, QuestionDto) · AttemptDto (AnswerDto) · XpEntryDto
│   │                  AiUsageLogDto · UserRewardDto · NotificationDto · FeedbackDto
│   ├── Account/       AuthUserDto.cs · UpdateFcmTokenRequestDto.cs
│   ├── Gamification/  LeaderboardDto.cs
│   └── Admin/         DashboardStatsDto.cs · UserSummaryDto.cs · UserActivityDto.cs
│                      AiUsageStatsDto.cs · ReportDto.cs
│
├── Models/                                # ViewModel cho Razor View (giữ nguyên)
│   ├── ErrorViewModel.cs · LoginViewModel.cs · DashboardViewModel.cs
│   ├── UserListViewModel.cs · UserDetailViewModel.cs · AiUsageViewModel.cs · SettingViewModel.cs
│   ├── NotificationListViewModel.cs · NotificationFormViewModel.cs
│   └── FeedbackListViewModel.cs · FeedbackDetailViewModel.cs · ReportViewModel.cs
│
├── Interfaces/
│   ├── Repositories/  IUnitOfWork.cs · IUserRepository.cs · IConversationRepository.cs
│   │                  IGameRepository.cs · IQuizAttemptRepository.cs · IXpLedgerRepository.cs
│   │                  IRewardRepository.cs · INotificationRepository.cs · IFeedbackRepository.cs
│   │                  IAiUsageLogRepository.cs · IAppSettingRepository.cs · ISyncLogRepository.cs (MỚI)
│   ├── Services/      IAuthService.cs · ISettingService.cs · IAccountService.cs · ISyncService.cs
│   │                  IGamificationService.cs
│   │                  INotificationService.cs · IReminderService.cs · IFeedbackService.cs
│   │                  IDashboardService.cs · IUserManagementService.cs · IAiUsageService.cs
│   │                  IReportService.cs
│   ├── Sync/          ISyncHandler.cs        # 1 lớp / 1 loại dữ liệu đồng bộ (Mục 9.2)
│   └── Integrations/  IAuthProvider.cs · IPushSender.cs
│
├── Services/                              # 12 service (Mục 7)
│   ├── AuthService.cs · SettingService.cs · AccountService.cs · GamificationService.cs
│   ├── Sync/
│   │   ├── SyncService.cs                 # điều phối push / pull, gọi đúng handler theo `entity`
│   │   └── Handlers/                      # 10 lớp: ProfileSyncHandler · ConversationSyncHandler
│   │                                        MessageSyncHandler · GameSyncHandler · AttemptSyncHandler
│   │                                        XpSyncHandler · AiUsageSyncHandler · UserRewardSyncHandler
│   │                                        NotificationSyncHandler · FeedbackSyncHandler
│   ├── NotificationService.cs · ReminderService.cs · FeedbackService.cs
│   └── DashboardService.cs · UserManagementService.cs · AiUsageService.cs · ReportService.cs
│
├── Repositories/                          # Nơi DUY NHẤT dùng MentorDbContext
│   ├── UnitOfWork.cs                      # + ExecuteForUserAsync(userId, …): transaction + khóa theo user
│   ├── UserRepository.cs · ConversationRepository.cs · GameRepository.cs · QuizAttemptRepository.cs
│   ├── XpLedgerRepository.cs · RewardRepository.cs · NotificationRepository.cs
│   ├── FeedbackRepository.cs · AiUsageLogRepository.cs · AppSettingRepository.cs
│   └── SyncLogRepository.cs               # MỚI — ghi / đọc / dọn sync_logs
│
├── Integrations/                          # Gọi dịch vụ ngoài, chỉ được gọi từ Service
│   ├── SupabaseAuthClient.cs              # IAuthProvider — Admin đăng nhập bằng email / mật khẩu
│   └── FcmPushSender.cs                   # IPushSender — gửi push qua FCM
│
├── Jobs/
│   ├── NotificationJob.cs                 # Hangfire: gửi thông báo hẹn giờ, nhắc ôn, tổng kết
│   ├── SyncLogCleanupJob.cs               # MỚI — Hangfire: mỗi ngày xóa sync_logs cũ hơn 30 ngày
│   └── SyncPurgeJob.cs                    # MỚI — Hangfire: mỗi ngày xóa thật bản ghi có deleted_at cũ hơn
│                                            30 ngày (TOMBSTONE_DAYS, `11` Mục 3.7)
│
├── Helpers/                               # Dùng chung, KHÔNG chứa nghiệp vụ
│   ├── AppConstants.cs                    # role, status, policy, sync type, setting key…
│   ├── AppException.cs                    # StatusCode + ErrorCode + Message
│   ├── ApiExceptionHandler.cs             # Lỗi ở /api/* ⇒ JSON ApiResponse
│   ├── ClaimsExtensions.cs                # User.GetUserId()
│   └── UserClaimsTransformation.cs        # JWT Supabase: sub ⇒ user_id, role, status
│
├── MentorDB/
│   ├── MentorDbContext.cs                 # DbSet + OnModelCreating (Fluent API)
│   ├── Entities/                          # 1 class = 1 bảng: 16 bảng nghiệp vụ + AiModel.cs (model + nhà
│   │                                        cung cấp AI, MỚI) + SyncLog.cs (nhật ký, MỚI); bảng đồng bộ có thêm 5 cột
│   │                                        uid · row_version · sync_seq · is_deleted · deleted_at (Mục 5.1)
│   ├── Migrations/                        # Sinh bởi `dotnet ef migrations add`
│   └── Scripts/
│       ├── 01_auth_user_trigger.sql       # Tạo dòng users khi có tài khoản Supabase Auth mới
│       ├── 02_seed_data.sql               # app_settings mặc định (quota, prompt, model, config.version) +
│       │                                    level_rewards
│       └── 03_sync_seq.sql                # MỚI — sequence sync_seq + trigger gán sync_seq mỗi lần ghi (Mục 5.6)
│                                            + trigger tự tăng config.version (Mục 5.7)
│
├── Views/                                 # Giữ nguyên
│   ├── _ViewImports.cshtml · _ViewStart.cshtml
│   ├── Shared/        _LayoutAdmin.cshtml · Error.cshtml · _ValidationScriptsPartial.cshtml
│   │                  Partials/ (_Sidebar · _Header · _Footer · _Pagination · _AlertMessage)
│   ├── Login/Index.cshtml · Dashboard/Index.cshtml
│   ├── User/Index.cshtml · Details.cshtml
│   ├── AiUsage/Index.cshtml · Errors.cshtml · Quota.cshtml
│   ├── Setting/Index.cshtml
│   ├── Notification/Index.cshtml · Create.cshtml · Edit.cshtml · Details.cshtml
│   ├── Feedback/Index.cshtml · Details.cshtml
│   └── Report/Index.cshtml
│
└── wwwroot/                               # Giữ nguyên
    ├── mentor/                            # CoreUI Free Bootstrap Admin 5.x
    ├── css/site.css · js/dashboard.js · js/report.js
    └── favicon.ico
```

**Đã bỏ so với bản trước** (nghiệp vụ chuyển về app):

| Thư mục | File bỏ |
|---|---|
| `Controllers/Api/Pull` | `HistoryPullApiController`, `ProgressPullApiController` |
| `Controllers/Api/Push` | `ChatPushApiController`, `UploadPushApiController`, `HistoryPushApiController`, `GamePushApiController`, `GamificationPushApiController`, `NotificationPushApiController`, `FeedbackPushApiController` |
| `Services` (+ interface) | `AiGatewayService`, `UploadService`, `HistoryService`, `ProgressService` |
| `Integrations` (+ interface) | `DeepSeekProvider`, `OpenAiProvider`, `SupabaseStorage` |
| `Helpers` | `AiPrompts` (prompt nay là dữ liệu trong `app_settings`) |
| `DTOs` | `Upload/`, `History/`, `Progress/`, `Ai/` và các DTO request của Chat, Game, Feedback |
| **Bỏ ở v3 (API mới)** | `Controllers/Api/Pull/`, `Push/`, `Status/` (11 controller) ⇒ gộp thành 4 controller · `ChatService`, `GameService` ⇒ các `SyncHandler` · bảng `sync_requests`, `SyncRequestRepository`, `SyncCleanupJob` ⇒ thay bằng `uid` + `row_version` · `PagedResultDto`, `SyncStatusDto`, `SyncResultDto` (kèm `SyncIdDto`), `RewardDto` |

---

## 4. Thư viện

| Package (NuGet, bản 10.x) | Dùng làm gì |
|---|---|
| `Npgsql.EntityFrameworkCore.PostgreSQL` | Kết nối PostgreSQL của Supabase |
| `EFCore.NamingConventions` | Tự đổi tên cột sang `snake_case` |
| `Microsoft.EntityFrameworkCore.Design` + `.Tools` | Lệnh `dotnet ef migrations` |
| `Microsoft.AspNetCore.Authentication.JwtBearer` | Kiểm tra JWT Supabase mà app gửi lên |
| `Hangfire.AspNetCore` + `Hangfire.PostgreSql` | Job định kỳ: thông báo hẹn giờ, nhắc ôn, dọn `sync_logs`, dọn dấu xóa |
| `FirebaseAdmin` | Gửi push FCM |

- Có sẵn trong ASP.NET Core, không cần cài: Cookie Authentication (Admin), `HttpClient` (gọi Supabase Auth), `System.Text.Json`.
- Giao diện Admin: CoreUI (Bootstrap 5) + Chart.js, đặt trong `wwwroot/mentor`.
- **Không còn** gọi DeepSeek, ChatGPT, Supabase Storage.

`appsettings.json` chỉ còn: `ConnectionStrings:SupabaseDb` · `Supabase:Url`, `Supabase:AnonKey` · `Firebase:CredentialPath`. Secret đặt bằng User Secrets, không commit. Cấu hình AI (provider, URL, model, khóa) **không** nằm ở đây: Admin nhập ở trang Setting, lưu trong `app_settings` (khóa `ai.*`, Mục 5.7).

---

## 5. API cho Android

### 5.1 Nguyên tắc App-first

App ghi Room trước; server chỉ **nhận backup**, **trả lại khi app khôi phục** và **cấp cấu hình**. Tóm tắt — ⚠️ chi tiết và cách làm ở **`11_Dong_Bo_Du_Lieu.md`** (Mục 2.1, 2.2, 3.5–3.7):

- **S1** bản ghi định danh bằng `uid` (app sinh; server sinh cho thông báo) · **S2** push gửi snapshot + `rowVersion` · **S3** server chỉ ghi khi `rowVersion` lớn hơn.
- **S4** `sync_seq` (trigger) để pull theo con trỏ · **S5** mỗi field một bên sở hữu · **S6** xóa mềm `is_deleted` + `deleted_at`, `SyncPurgeJob` xóa thật sau 30 ngày.
- **S7** server tin dữ liệu app: không gọi AI, không chấm lại, không tính lại XP; chỉ tính `cost_usd` và `users.total_xp = SUM(xp_ledger)`.
- Bảng đồng bộ có thêm 5 cột `uid`, `row_version`, `sync_seq`, `is_deleted`, `deleted_at` (`deleted_at` chỉ server dùng, không có trong DTO).

**Khung chung:** tiền tố `/api/v1`, header `Authorization: Bearer <JWT Supabase>`, mọi response bọc trong `ApiResponse`, tên field camelCase, thời gian ISO 8601 UTC.

```json
{ "success": true,  "message": null, "data": { }, "errorCode": null }
{ "success": false, "message": "Tài khoản đã bị khóa", "data": null, "errorCode": "ACCOUNT_LOCKED" }
```

| HTTP | Khi nào | `errorCode` |
|---|---|---|
| 200 | Thành công. Với push: **kể cả khi có mục lỗi**, kết quả từng mục nằm trong `results` | `null` |
| 400 | Sai khung request: thiếu `changes`, quá 100 mục, `entity` không hợp lệ | `VALIDATION_ERROR` |
| 401 | Thiếu, sai hoặc hết hạn JWT | — |
| 403 | Tài khoản bị khóa | `ACCOUNT_LOCKED` |
| 429 | Vượt rate limit của `/api/v1/sync/*` (`11` Mục 3.8, D7d). App coi như lỗi mạng | — |
| 500 | Lỗi không lường trước | `SERVER_ERROR` |

### 5.2 Danh sách — 5 endpoint, khớp 4 Api của app (`06`, Mục 4)

| Api ở app | Endpoint (`/api/v1/…`) | App gọi khi | Controller → Service |
|---|---|---|---|
| `ConfigApi` | `GET /config?version=` | **Mỗi lần đăng nhập** (không gửi `version` ⇒ luôn trả đủ) · đầu mỗi lượt đồng bộ (kèm `latestSeq` để biết loại nào cần pull) | `ConfigApiController` → `SettingService` |
| `SyncApi` | `POST /sync/push` | `SyncWorker` có dòng Outbox đang chờ | `SyncApiController` → `SyncService` |
| | `GET /sync/pull?entity=&after=&limit=` | Đăng nhập (tải hồ sơ) · mỗi lượt đồng bộ (khôi phục, nhận thông báo, trả lời phản hồi) | |
| `AccountApi` | `PUT /me/fcm-token` | Đăng nhập · FCM cấp token mới | `AccountApiController` → `AccountService` |
| `LeaderboardApi` | `GET /leaderboard` | Mở màn xếp hạng. Cần mạng, app **không** lưu Room | `LeaderboardApiController` → `GamificationService` |

Mọi dữ liệu của user đi qua đúng 2 cổng `push` / `pull`. Thêm chức năng mới **không cần thêm endpoint**, chỉ thêm 1 loại `entity` (Mục 9.2).

### 5.3 10 loại dữ liệu đồng bộ (`entity`)

| `entity` | Bảng server | `data` (DTO) | Sửa được sau khi tạo | Field **server** sở hữu |
|---|---|---|---|---|
| `profile` | `users` | `ProfileDto` (displayName, educationLevel, explanationStyle, subjects[], urlAvt, level, currentStreak, longestStreak, updatedAt; pull trả thêm email, totalXp) | Có | email, role, status, total_xp |
| `conversation` | `conversations` + `conversation_summary` | `ConversationDto` (title, subject, isFavorite, summary, createdAt, updatedAt) | Có: title, subject, isFavorite, summary | — |
| `message` | `messages` | `MessageDto` (`conversationUid`, sender, content, imageUrl, bookmark, requestId, createdAt) | Có: bookmark | — |
| `game` | `games` + `quizzes` + `questions` | `GameBundleDto` trọn gói (conversationUid, gameMode, topic, createdAt, `quizzes[]`: uid, title, totalPoints, timeLimitMinutes, difficultyQuizzes, xpReward, createdAt, `questions[]`: uid, questionText, questionType, optionA–D, correctAnswer, acceptedAnswers[], explanation, difficultyQuestions, points, position) | Không (chỉ xóa) | — |
| `attempt` | `quiz_attempts` + `quiz_answers` | `AttemptDto` (quizUid, status, score, isXpRewarded, requestId, startedAt, completedAt, `answers[]`: questionUid, selectedAnswer, isCorrect, pointsEarned, needRemember). App chỉ gửi khi bài đã `DONE`; `xp_earned` chỉ ở app, không gửi | Có: needRemember của câu trả lời | — |
| `xp` | `xp_ledger` | `XpEntryDto` (sourceType, sourceRefUid, xpAmount, createdAt) | Không | — |
| `ai_usage` | `ai_usage_logs` | `AiUsageLogDto` (feature, provider, model, inputTokens, outputTokens, status, errorMessage, createdAt). `provider`, `model` là chuỗi = `ai.<vị trí>_provider` / `_model` đang dùng; server **không** kiểm theo danh sách cố định, tra cặp này trong `ai_models` ⇒ `model_id` (không có ⇒ NULL) | Không | cost_usd, model_id |
| `user_reward` | `user_level_rewards` | `UserRewardDto` (rewardId, status `unclaimed` \| `claimed`, unlockedAt, claimedAt) | Có: claimed | — |
| `notification` | `notifications` | `NotificationDto` (type, title, body, isRead, sentAt, createdAt). Server tạo; app chỉ gửi lên `isRead` | Có: isRead | mọi field trừ `isRead` |
| `feedback` | `feedback` | `FeedbackDto` (category, content, status, adminNote, createdAt) | Không (phía app) | status, adminNote |

Thời gian trong `data` là chuỗi ISO 8601 UTC; server lưu vào cột `created_at` / `updated_at` sẵn có của bảng.

**Thứ tự cha → con** (app gửi và pull theo đúng thứ tự này): `profile → conversation → message → game → attempt → xp → ai_usage → user_reward → notification → feedback`.

### 5.4 `POST /sync/push` — nhận backup

Nhận ≤ 100 mục (cha trước con); mỗi mục xử lý trong 1 transaction riêng qua `ExecuteForUserAsync`; trả 1 kết quả / mục: `APPLIED` · `IGNORED` · `RETRY` (`PARENT_MISSING`, `SERVER_ERROR`) · `REJECTED` (`VALIDATION_ERROR`, `FORBIDDEN`). Mỗi request ghi 1 dòng `sync_logs` (chỉ để Admin xem, giữ 30 ngày).

⚠️ Khung JSON, quy tắc từng mục, chạm khi `IGNORED` (D1), gộp field (D3), xóa (D5), kiểm tra giới hạn (D7c): **`11_Dong_Bo_Du_Lieu.md`** Mục 2.4, 2.6, 3.1, 3.2, 3.5–3.8.

### 5.5 `GET /sync/pull` — trả lại dữ liệu đã backup

Trả bản ghi của user có `sync_seq > after` (≤ 200 / trang, gồm cả bản đã xóa) kèm `nextAfter`, `hasMore`. ⚠️ Chi tiết: **`11_Dong_Bo_Du_Lieu.md`** Mục 2.6, 3.1, 3.10.

### 5.6 Pull không sót — khóa theo user

Mọi lệnh ghi dữ liệu của 1 user (push, Admin sửa phản hồi, gửi thông báo) chạy qua `unitOfWork.ExecuteForUserAsync(userId, …)` = transaction + `pg_advisory_xact_lock(userId)`; `sync_seq` gán bằng trigger trong `Scripts/03_sync_seq.sql`. ⚠️ Lý do và chi tiết: **`11_Dong_Bo_Du_Lieu.md`** Mục 2.4.

### 5.7 `GET /config` — cấu hình + mốc dữ liệu

App gọi ở đầu **mỗi** lượt đồng bộ, nên endpoint này trả luôn 2 thứ: cấu hình (nếu đã đổi) và **`latestSeq`** — `sync_seq` lớn nhất của từng loại dữ liệu của user. Nhờ vậy lượt đồng bộ không có gì mới chỉ tốn **1 request**, không cần API kiểm tra riêng.

```json
// GET /api/v1/config?version=12
{ "changed": true, "version": 13,
  "settings": { "quota.chat_per_day": 30, "game.max_questions": 20, "prompt.chat": "…",
                "ai.primary_provider": "deepseek", "ai.primary_base_url": "https://api.vilao.ai/v1",
                "ai.primary_model": "deepseek-v4.1-flash", "ai.primary_api_key": "…",
                "ai.fallback_provider": "vilao", "ai.fallback_base_url": "https://api.vilao.ai/v1",
                "ai.fallback_model": "vgpt/gpt-6.1-sol", "ai.fallback_api_key": "…",
                "ai.image_provider": "vilao", "ai.image_base_url": "https://api.vilao.ai/v1",
                "ai.image_model": "…", "ai.image_api_key": "…" },
  "rewards":  [ { "rewardId": 1, "levelRequired": 2, "rewardName": "Avatar Cú mèo",
                  "rewardType": "avatar", "rewardValue": "owl" } ],
  "latestSeq": { "profile": 120, "conversation": 1490, "message": 1533, "game": 0, "attempt": 0,
                 "xp": 1530, "ai_usage": 1531, "user_reward": 0, "notification": 1544, "feedback": 980 } }

// App đã có bản 13 ⇒ { "changed": false, "version": 13, "latestSeq": { … } }
```

**`version` — tự tăng bằng trigger.** `version` là setting `config.version`. Trigger trong `Scripts/03_sync_seq.sql` tăng nó mỗi khi `app_settings`, `level_rewards` hoặc `ai_models` thay đổi, dù sửa từ Web Admin, Supabase Dashboard hay script SQL. `SettingService` **không** tự cộng.

```sql
CREATE SEQUENCE config_version_seq;

CREATE FUNCTION bump_config_version() RETURNS trigger AS $$
BEGIN
  UPDATE app_settings SET setting_value = to_jsonb(nextval('config_version_seq')), updated_at = now()
  WHERE setting_key = 'config.version';
  RETURN NULL;
END $$ LANGUAGE plpgsql;

-- pg_trigger_depth() = 0: lệnh UPDATE bên trong hàm không gọi lại trigger ⇒ không lặp vô hạn
CREATE TRIGGER trg_settings_version AFTER INSERT OR UPDATE OR DELETE ON app_settings
  FOR EACH STATEMENT WHEN (pg_trigger_depth() = 0) EXECUTE FUNCTION bump_config_version();
CREATE TRIGGER trg_rewards_version AFTER INSERT OR UPDATE OR DELETE ON level_rewards
  FOR EACH STATEMENT WHEN (pg_trigger_depth() = 0) EXECUTE FUNCTION bump_config_version();
CREATE TRIGGER trg_ai_models_version AFTER INSERT OR UPDATE OR DELETE ON ai_models
  FOR EACH STATEMENT WHEN (pg_trigger_depth() = 0) EXECUTE FUNCTION bump_config_version();
```

**`latestSeq`** — `MAX(sync_seq)` từng loại của user (chưa có ⇒ `0`); app bỏ qua pull loại không có gì mới. Chỉ là gợi ý, lệch thì cùng lắm pull thừa 1 lần. ⚠️ Chi tiết: **`11_Dong_Bo_Du_Lieu.md`** Mục 3.10.

**Phạm vi:**
- Chỉ trả các khóa app được đọc: `quota.*`, `game.*`, `xp.*`, `ai.*`, `prompt.*`, `abuse.*` (danh sách khóa ở `06`, Mục 6.1). `config.version` **không** nằm trong `settings` — trả ở field `version`.
- `changed = false` chỉ khi `version` app gửi **bằng** `config.version` hiện tại; khác (kể cả lớn hơn, vd DB bị dựng lại) hoặc không gửi ⇒ `changed = true`, gửi đủ `settings` + `rewards`.
- **Cấu hình AI theo 3 vị trí** `primary` (chính) · `fallback` (dự phòng) · `image` (tạo ảnh), mỗi vị trí 4 khóa `ai.<vị trí>_provider`, `_base_url`, `_model`, `_api_key`. Provider phải tương thích chuẩn OpenAI (`/chat/completions`, `/images/generations`).
  - `app_settings` chỉ lưu `ai.<vị trí>_provider` + `ai.<vị trí>_model`. `SettingService` tra cặp này trong bảng **`ai_models`** (chỉ server: provider, model, base_url, api_key, giá token) rồi **ghép** thêm `ai.<vị trí>_base_url`, `ai.<vị trí>_api_key` vào `settings` ⇒ app vẫn nhận đủ 12 khóa, không biết tới `ai_models`. Không tìm thấy ⇒ 2 khóa ghép là chuỗi rỗng (app dùng mặc định / `BuildConfig` bản debug).
  - `ai_models` còn dùng để tính `cost_usd = input_tokens × input_price_per_1m / 10⁶ + output_tokens × output_price_per_1m / 10⁶` khi nhận `ai_usage`.
  - Admin đổi ở trang Setting ⇒ `config.version` tăng ⇒ lượt đồng bộ kế app dùng provider / URL / model / khóa mới, không cần ra bản app mới.
- Danh mục reward (`level_rewards`) đi kèm cấu hình vì là dữ liệu chung do Admin quản lý, không thuộc riêng user nào.
- Admin đổi cấu hình thì server **không** gửi FCM; mọi máy áp dụng từ lượt đồng bộ kế (mở app, có dữ liệu mới, kéo làm mới).

### 5.8 `PUT /me/fcm-token` và `GET /leaderboard`

| Endpoint | Request / Response | Ghi chú |
|---|---|---|
| `PUT /me/fcm-token` | `{ "fcmToken": "…" }` ⇒ không có `data` | Ghi `users.fcm_token`; gửi lại cùng token không sao |
| `GET /leaderboard` | `LeaderboardDto`: top 50 tuần + hạng của tôi | Tính từ `xp_ledger` đã backup; app hiện ngay, không lưu Room |

**`GET /leaderboard`:** tuần = thứ Hai 00:00 → thứ Hai kế theo **giờ Việt Nam (UTC+7)**; `weekStart` / `weekEnd` trả dạng UTC ISO (vd `2026-11-15T17:00:00.0000000Z`). `weeklyXp` = tổng `xp_amount` (bỏ dòng `is_deleted`) có `created_at` trong tuần. Xếp hạng: XP giảm ⇒ `level` cao hơn ⇒ `user_id` nhỏ hơn — **hạng liên tiếp** (1, 2, 3…). **Ẩn user bị khóa.** `userUid` = `auth_user_id`; không trả email. `myEntry` = dòng của người gọi (kể cả ngoài top 50), tuần này chưa có XP ⇒ `null`. Endpoint này và `/config` **không** bị rate limit (chỉ `/sync/*`).

### 5.9 Endpoint đã bỏ

Bản v1: `PATCH /me` · `POST /conversations`, `/conversations/check-duplicate`, `/conversations/{id}/messages`, `…/improve` · `POST /uploads` · `/history/*` · `POST /games`, `GET /games/{id}` · `/progress/*` · `GET /gamification/me` · `POST /rewards/{id}/claim` · `PATCH /notifications/*` · `POST /feedback`.

Bản v2: `GET /me` · `GET /conversations`, `/conversations/{id}/messages` · `GET /games` · `GET /sync/attempts`, `/sync/xp` · `GET /rewards` · `GET /notifications` · `GET /feedback` ⇒ gộp vào `GET /sync/pull` · `POST /sync` ⇒ `POST /sync/push` · `GET /sync/status` ⇒ `version` + `latestSeq` của `GET /config`.

### 5.10 ⚠️ QUAN TRỌNG — Đồng bộ dữ liệu: đọc `11_Dong_Bo_Du_Lieu.md`

> Toàn bộ thiết kế và giải pháp đồng bộ (10 tiêu chí, D1–D9) nằm ở **`11_Dong_Bo_Du_Lieu.md`** — tài liệu gốc, **bắt buộc đọc** trước khi viết bất kỳ phần nào dưới đây. Mục 5.1–5.7 là hợp đồng API (phần đồng bộ trong đó chỉ là tóm tắt); chỗ nào khác nhau thì theo `11`.

| Khi làm (server) | Đọc ở `11` |
|---|---|
| `*SyncHandler.ApplyAsync` (nhận push) | Mục 2.6 · 3.1 (D1) · 3.2 (D3) · 3.5 · 3.6 · 3.7 (D5) · 3.8 (D7c) |
| `*SyncHandler.PullAsync`, `GET /config` (`latestSeq`) | Mục 2.6 · 3.7 · 3.10 (D9) |
| `SyncService`, `UnitOfWork.ExecuteForUserAsync`, trigger `sync_seq`, `sync_logs` | Mục 2.4 · 2.7 |
| Admin sửa / xóa dữ liệu của user (thông báo, phản hồi) | Mục 2.4 (khóa theo user) · 3.7 (xóa mềm) |
| `Program.cs`: rate limit, nén response | Mục 3.8 (D7d) · 3.10 (D9) |
| `Scripts/04_security.sql` (RLS, quyền Storage) | Mục 3.8 (D7a, D7b) |

---

## 6. Web Admin — `Controllers/Web` (giữ nguyên)

Route mặc định `{controller=Login}/{action=Index}/{id?}`. Số liệu lấy từ **dữ liệu app đã backup**.

| Controller | Action | Chức năng | Service |
|---|---|---|---|
| `LoginController` | `Index` [GET/POST] · `Logout` | Đăng nhập Admin ⇒ Cookie | `AuthService` |
| `DashboardController` | `Index` · `ChartData` | ADM01 | `DashboardService` |
| `UserController` | `Index` · `Details` · `ChangeStatus` | ADM02 (khóa / mở khóa); `Details` có thêm mục "Lịch sử đồng bộ" (đọc `sync_logs`) | `UserManagementService` |
| `AiUsageController` | `Index` · `Errors` · `Quota` | ADM03.01–03.04 | `AiUsageService` |
| `SettingController` | `Index` · `Save` | ADM03.03, ADM03.05: quota, prompt, chọn provider + model cho 3 vị trí AI; thêm / sửa / xóa dòng `ai_models` (base_url, khóa, giá token) | `SettingService` |
| `NotificationController` | `Index` · `Create` · `Edit` · `Delete` · `Details` | ADM04.01–04.05 | `NotificationService` |
| `FeedbackController` | `Index` · `Details` · `Update` | ADM04.06–04.11 | `FeedbackService` |
| `ReportController` | `Index` · `Export` (CSV) | ADM05 | `ReportService` |

---

## 7. Services và Repositories

| Service | Việc | Gọi từ |
|---|---|---|
| `AuthService` | Admin đăng nhập qua Supabase Auth; tra `auth_user_id` ⇒ user cho JWT của app | `LoginController`, `UserClaimsTransformation` |
| `SettingService` | Đọc / sửa `app_settings`, danh mục reward và `ai_models` (`config.version` do trigger tự tăng); gom dữ liệu cho `GET /config`: cấu hình khi `version` khác (ghép `ai.<vị trí>_base_url` / `_api_key` từ `ai_models`) + `latestSeq` của user | `ConfigApiController`, `SettingController` |
| `AccountService` | Lưu FCM token | `AccountApiController` |
| **`SyncService`** | **Điều phối push / pull**: kiểm khung request, chọn `ISyncHandler` theo `entity`, chạy mỗi mục trong `ExecuteForUserAsync`; xong push thì ghi 1 dòng `sync_logs` · dọn log cũ · xóa thật dấu xóa quá 30 ngày | `SyncApiController`, `SyncLogCleanupJob`, `SyncPurgeJob` |
| `Sync/Handlers/*SyncHandler` (10 lớp) | 1 lớp / 1 `entity`: `ApplyAsync` (thêm / cập nhật theo `uid` + `rowVersion`, kiểm tra cha), `PullAsync` (đọc theo `sync_seq`), chuyển DTO ⇄ Entity | `SyncService` |
| `GamificationService` | Bảng xếp hạng tuần (tính từ `xp_ledger` đã backup) | `LeaderboardApiController` |
| `NotificationService` | Admin tạo / sửa / xóa thông báo; khi gửi: tạo dòng cho từng user (server sinh `uid`) qua `ExecuteForUserAsync` ⇒ FCM báo app đồng bộ | `NotificationController`, Job |
| `ReminderService` | Tìm người cần nhắc (từ dữ liệu đã backup) rồi gọi `NotificationService` | `NotificationJob` |
| `FeedbackService` | Admin phân loại, đổi trạng thái, ghi chú — ghi qua `ExecuteForUserAsync` để app pull được | `FeedbackController` |
| `DashboardService` · `UserManagementService` · `AiUsageService` · `ReportService` | Số liệu và quản trị cho Admin | Controller Web cùng tên |

**Repositories:** 10 repository nghiệp vụ như cũ (bảng con đi cùng bảng cha) + `SyncLogRepository` + `UnitOfWork`. `UserManagementService` đọc `sync_logs` qua `SyncLogRepository` cho trang chi tiết user. Repository của bảng đồng bộ có thêm `GetByUidAsync(uid)` và `GetChangedAsync(userId, after, limit)`. Handler chỉ dùng repository, không dùng `MentorDbContext`.

---

## 8. Xác thực và phân quyền

| Cổng | Người dùng | Cách xác thực | Policy |
|---|---|---|---|
| `/api/v1/*` | Student (app) | **JWT Bearer** do Supabase Auth cấp | `Student`: có `user_id` và `status = active` |
| Trang Admin | Admin | **Cookie** | `Admin`: role `admin` |

```
App:   đăng ký / đăng nhập thẳng với Supabase Auth ─► nhận JWT ─► gửi kèm mọi request
       JwtBearer kiểm tra chữ ký, hạn dùng ─► UserClaimsTransformation: sub ─► user_id, role, status
       ─► Policy "Student" (bị khóa ⇒ 403 ACCOUNT_LOCKED) ─► Controller dùng CurrentUserId

Admin: POST /Login ─► AuthService ─► SupabaseAuthClient kiểm tra mật khẩu ─► kiểm tra role = admin, status = active
       ─► tạo Cookie ─► vào /Dashboard
```

- Dòng `users` được tạo tự động bằng trigger SQL (`Scripts/01_auth_user_trigger.sql`) khi có tài khoản Supabase Auth mới.
- Kiểm JWT: chữ ký bằng **JWKS** `{Supabase:Url}/auth/v1/.well-known/jwks.json` (khóa bất đối xứng, không giữ JWT secret) · `iss = {Supabase:Url}/auth/v1` · `aud = authenticated`. Role của hệ thống gắn vào `ClaimTypes.Role` (claim `role` của JWT Supabase luôn là `authenticated`).
- 403 ở `/api/*` có body `ApiResponse`: `status = locked` ⇒ `ACCOUNT_LOCKED`; chưa có dòng `users` ⇒ `FORBIDDEN`. 401 không có body.
- Mọi cách đăng nhập của app (email, Google, Facebook) đều ra cùng 1 JWT Supabase ⇒ server không phân biệt.
- Tạo Admin: tạo user trong Supabase Dashboard rồi đổi `role = 'admin'`.

---

## 9. Cách triển khai

### 9.1 Công thức 9 bước cho mọi chức năng

| Bước | Viết gì | Ở đâu |
|---|---|---|
| 1 | Entity (1 class = 1 bảng) + khai báo trong `MentorDbContext` | `MentorDB/Entities/` |
| 2 | Interface Repository | `Interfaces/Repositories/` |
| 3 | Repository (LINQ / EF Core, không `SaveChanges`) | `Repositories/` |
| 4 | DTO vào / ra — tên và field giống DTO của app | `DTOs/<Nhóm>/` |
| 5 | Interface Service | `Interfaces/Services/` |
| 6 | Service: kiểm tra quyền sở hữu ⇒ gọi Repository ⇒ `SaveChangesAsync()` ⇒ trả DTO | `Services/` |
| 7 | Controller: nhận request ⇒ gọi Service ⇒ trả `ApiResponse` (API) hoặc `View` (Web) | `Controllers/Api/…` hoặc `Controllers/Web/` |
| 8 | View + ViewModel (chỉ Web Admin) | `Views/`, `Models/` |
| 9 | `AddScoped` trong `Program.cs` rồi test bằng `AIStudyMentor.http` | `Program.cs` |

### 9.2 `SyncService` — phần lõi của kho backup

`SyncApiController` → `SyncService` → `handlers[entity]`: mỗi loại dữ liệu 1 lớp `ISyncHandler` (`ApplyAsync` cho push, `PullAsync` cho pull) trong `Services/Sync/Handlers/`, đăng ký `AddScoped<ISyncHandler, …>` trong `Program.cs`. Thêm loại mới: 5 cột + trigger ⇒ DTO `Records/` ⇒ 1 handler ⇒ 1 dòng `AddScoped`; **không** sửa `SyncService`, không thêm endpoint.

⚠️ Luồng push / pull từng bước, interface, DTO, quy tắc `ApplyAsync` / `PullAsync`: **`11_Dong_Bo_Du_Lieu.md`** Mục 2.4, 2.6, 2.7 và Phần 3.

### 9.3 Thứ tự làm

| Giai đoạn | Làm theo thứ tự | Kiểm tra được |
|---|---|---|
| **0. Khung** | Tạo project MVC .NET 10 ⇒ tạo đủ thư mục Mục 3 ⇒ đưa CoreUI vào `wwwroot/mentor` ⇒ `_LayoutAdmin` + Partials | Trang trắng có sidebar |
| **1. Database** | 16 Entity nghiệp vụ + `AiModel` + `SyncLog` (bảng đồng bộ có `uid`, `row_version`, `sync_seq`, `is_deleted`, `deleted_at`) ⇒ `MentorDbContext` ⇒ migration ⇒ chạy `Scripts/01`, `02`, `03` trên Supabase · test tích hợp `Server_Web_Ai_Study_Mentor.Tests/` (xUnit + PostgreSQL cài trên máy, DB tạm mỗi lần chạy; chuỗi kết nối `ConnectionStrings:TestPostgresAdmin` trong User Secrets của project test) — `dotnet test` | Thấy các bảng, dữ liệu `app_settings` mặc định; sửa 1 dòng thì `sync_seq` tăng; sửa `app_settings` trong Supabase Dashboard thì `config.version` tăng |
| **2. Nền tảng** | `AppConstants` ⇒ `AppException` ⇒ `ApiResponse` ⇒ `UnitOfWork` (+ `ExecuteForUserAsync`) ⇒ `ApiExceptionHandler` | Lỗi ở `/api/*` trả đúng khung JSON |
| **3. Xác thực** | JwtBearer + Cookie trong `Program.cs` ⇒ `UserClaimsTransformation` ⇒ 2 policy ⇒ `ApiBaseController`, `AdminBaseController` ⇒ `SupabaseAuthClient` + `AuthService` + `LoginController` | Không token ⇒ 401; Admin đăng nhập được |
| **4. Cấu hình + tài khoản** | `SettingService` + `ConfigApiController` + `SettingController` ⇒ `AccountService` + `AccountApiController` | Admin đổi quota ⇒ `GET /config?version=<cũ>` trả `changed: true` và giá trị mới; `latestSeq` có đủ 10 loại |
| **5. Nhận backup** | DTO `Sync/`, `Records/` ⇒ `ISyncHandler` + `SyncService.PushAsync` + `SyncApiController` ⇒ `ApplyAsync` của 10 handler theo thứ tự `profile` → `feedback` | Gửi 2 lần cùng mục ⇒ lần 2 `IGNORED`, chỉ 1 bản ghi; gửi `message` khi chưa có `conversation` ⇒ `RETRY`; mỗi lần push có 1 dòng `sync_logs` |
| **6. Trả dữ liệu** | `PullAsync` của 10 handler ⇒ `GET /sync/pull` ⇒ `GamificationService` + `LeaderboardApiController` | Đăng nhập máy khác thấy lại dữ liệu; pull 2 lần liền, lần 2 không còn mục nào |
| **7. Quản trị** | `UserManagementService` (khóa user) ⇒ `FeedbackService` ⇒ `AiUsageService` ⇒ `DashboardService`, `ReportService` + Chart.js | Khóa user ⇒ API của user đó trả 403; Admin trả lời phản hồi ⇒ pull `feedback` thấy |
| **8. Thông báo** | `FcmPushSender` ⇒ `NotificationService` + `NotificationController` ⇒ `ReminderService` + `NotificationJob` + Hangfire ⇒ `SyncLogCleanupJob`, `SyncPurgeJob` | Admin hẹn giờ ⇒ đến giờ máy nhận push, pull `notification` có thông báo |

> File dùng chung (`Program.cs`, `MentorDbContext.cs`, `AppConstants.cs`): mỗi người chỉ **thêm dòng** vào khối của mình.

---

## 10. Quyết định và điểm cần chốt

**Đã chốt (v3):** bỏ bảng `sync_requests` và `SyncCleanupJob`. Chặn ghi trùng và mất cập nhật bằng `uid` + `row_version` (S1–S3), pull không sót bằng `sync_seq` + khóa theo user (S4, Mục 5.6). Server có 16 bảng nghiệp vụ + 1 bảng cấu hình AI `ai_models` (model + nhà cung cấp + giá token, chỉ server) + 1 bảng nhật ký `sync_logs` (chỉ để Admin xem, không chặn trùng); bảng đồng bộ thêm 5 cột (gồm `deleted_at`), `ai_usage_logs` thêm `model_id` ⇒ cần cập nhật `ERD_UML/01_erd.puml`.

| # | Điểm còn mở | Đang đề xuất |
|---|---|---|
| 1 | Hai máy cùng sửa 1 bản ghi khi offline | **Đã chốt (`11` Mục 3.1, 3.2 — D1 + D2):** bản lên server trước thắng; app gộp version khi chưa gửi, server chạm bản ghi khi `IGNORED` nên máy kia nhận lại bản thắng khi pull ⇒ 2 máy luôn về cùng dữ liệu. Máy đến sau mất thay đổi ở field đó — chấp nhận ở MVP vì field sửa được ít (hồ sơ, bookmark, yêu thích, đã đọc). XP không bị ảnh hưởng vì là các dòng `xp_ledger` riêng |
| 2 | Khóa AI trả về cho mọi user đã đăng nhập qua `GET /config` | Chấp nhận ở MVP; dùng khóa có hạn mức chi tiêu, Admin đổi khóa ở trang Setting |
| 3 | Server tin điểm, XP, quota do app gửi | Chấp nhận ở MVP; Admin theo dõi qua trang AI Usage, User và khóa tài khoản bất thường |
| 4 | Nhắc ôn, tổng kết (F38–F41) | Giữ ở server (Hangfire + FCM), tính từ dữ liệu đã backup |
| 5 | Tệp ảnh / PDF | App upload thẳng lên Supabase Storage theo đường dẫn cố định `<authUid>/<messageUid>.<đuôi>` (upload lại không tạo tệp thừa); server chỉ lưu đường dẫn. Quyền bucket: user chỉ đọc / ghi thư mục của mình (`11` Mục 3.8, D7b) |
| 6 | Bản ghi đánh dấu xóa (`is_deleted`) giữ bao lâu? | **Đã chốt (`11` Mục 3.7, D5):** giữ 30 ngày (`TOMBSTONE_DAYS`) tính từ `deleted_at`, sau đó `SyncPurgeJob` xóa thật; máy không đồng bộ quá 30 ngày thì app tải lại toàn bộ + đối chiếu |
