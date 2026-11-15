# CẤU TRÚC SERVER (BACKEND + WEB ADMIN) — AI STUDY MENTOR

| | |
|---|---|
| **Phạm vi** | Web API cho Android + Web Admin (ASP.NET Core MVC) — **1 project** `AIStudyMentor` |
| **Chuẩn đối chiếu** | `06_Cau_Truc_Android_MVVM.md` (kiến trúc **App-first**: app gọi AI trực tiếp, mọi dữ liệu ghi Room trước rồi mới đồng bộ; server nhận backup và cấp cấu hình) |
| **Công nghệ** | ASP.NET Core .NET 10 · EF Core 10 + Npgsql · Supabase (PostgreSQL, Auth) · FCM · Hangfire · CoreUI + Chart.js |
| **Bản trước** | `_backup/05_Cau_Truc_Backend_WebAdmin_v1.md` (server xử lý nghiệp vụ và gọi AI). Code mẫu khung chung trong đó vẫn dùng được: `ApiResponse`, `AppException`, `ApiExceptionHandler`, `UserClaimsTransformation`, `LoginController`, `Program.cs` · `_backup/05_…_v2_api_cu.md` (11 API pull / push / status, chặn trùng bằng `sync_requests`) |
| **API (v3)** | **5 endpoint**: `GET /config` · `POST /sync/push` · `GET /sync/pull` · `PUT /me/fcm-token` · `GET /leaderboard`. Bản ghi định danh bằng `uid`, gửi lại không sai, không mất dữ liệu (Mục 5) |

---

## 1. Vai trò của server

```
Android App ──► Gemini / OpenAI · Supabase Auth · Supabase Storage      (gọi TRỰC TIẾP, không qua server)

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
│       ├── SettingController.cs           # ADM03.03, ADM03.05 (+ prompt, model và khóa AI)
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
│   └── SyncLogCleanupJob.cs               # MỚI — Hangfire: mỗi ngày xóa sync_logs cũ hơn 30 ngày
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
│   ├── Entities/                          # 1 class = 1 bảng: 16 bảng nghiệp vụ + SyncLog.cs (nhật ký,
│   │                                        MỚI); bảng đồng bộ có thêm 4 cột
│   │                                        uid · row_version · sync_seq · is_deleted (Mục 5.1)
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
| `Integrations` (+ interface) | `GeminiProvider`, `OpenAiProvider`, `SupabaseStorage` |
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
| `Hangfire.AspNetCore` + `Hangfire.PostgreSql` | Job định kỳ: thông báo hẹn giờ, nhắc ôn |
| `FirebaseAdmin` | Gửi push FCM |

- Có sẵn trong ASP.NET Core, không cần cài: Cookie Authentication (Admin), `HttpClient` (gọi Supabase Auth), `System.Text.Json`.
- Giao diện Admin: CoreUI (Bootstrap 5) + Chart.js, đặt trong `wwwroot/mentor`.
- **Không còn** gọi Gemini, OpenAI, Supabase Storage.

`appsettings.json` chỉ còn: `ConnectionStrings:SupabaseDb` · `Supabase:Url`, `Supabase:AnonKey` · `Firebase:CredentialPath`. Secret đặt bằng User Secrets, không commit. Khóa và model AI **không** nằm ở đây: Admin nhập ở trang Setting, lưu trong `app_settings`.

---

## 5. API cho Android

### 5.1 Nguyên tắc App-first

App ghi Room trước và xong thao tác ngay. Server chỉ **nhận backup**, **trả lại dữ liệu khi app khôi phục** và **cấp cấu hình**. Các nguyên tắc dưới đây giúp app gửi lại bao nhiêu lần cũng ra cùng một kết quả và không mất dữ liệu:

| # | Nguyên tắc | Tránh được |
|---|---|---|
| S1 | Mỗi bản ghi có **`uid`** (UUID) do nơi tạo sinh ra: app sinh cho dữ liệu của user, server sinh cho thông báo. Room, API và PostgreSQL dùng chung `uid`; `id` tự tăng của server chỉ dùng bên trong server | Không phải đổi `local_id` ⇄ `server_id`; con gửi cùng lô với cha |
| S2 | Push gửi **toàn bộ trạng thái hiện tại** của bản ghi (snapshot) kèm **`rowVersion`**. App tăng `rowVersion` thêm 1 mỗi lần sửa | Gửi lại sau khi rớt phản hồi không tạo bản ghi trùng; không mất lần sửa mới |
| S3 | Server chỉ ghi khi `rowVersion` gửi lên **lớn hơn** bản đang lưu. Bằng hoặc nhỏ hơn thì bỏ qua nhưng vẫn báo thành công | Bản cũ đè bản mới; không cần bảng nhớ `requestId` |
| S4 | Mỗi lần ghi, bản ghi nhận một **`sync_seq`** mới (sequence của PostgreSQL). Pull đọc theo con trỏ `after` | Pull đủ, không trùng, không phụ thuộc giờ của máy |
| S5 | Mỗi field có **một bên sở hữu** (Mục 5.3); server không ghi vào field của app và ngược lại | Admin sửa phản hồi không đè dữ liệu của app |
| S6 | Không xóa cứng: xóa nghĩa là `deleted: true` (cột `is_deleted`) | Máy khác cũng xóa theo khi pull |
| S7 | **Server tin dữ liệu app gửi**: không gọi AI, không chấm lại, không tính lại XP. Server chỉ tự tính `cost_usd` (từ số token) và `users.total_xp = SUM(xp_ledger)` | — |

**Cột thêm vào mỗi bảng đồng bộ ở PostgreSQL:** `uid uuid UNIQUE` · `row_version int` · `sync_seq bigint` (có chỉ mục `(user_id, sync_seq)`) · `is_deleted boolean`. Bảng con đi kèm bảng cha (`conversation_summary`, `quiz_answers`) không cần thêm cột; `quizzes`, `questions` chỉ cần `uid` (gửi / tải trong gói `game`, không sửa sau khi tạo).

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
| `profile` | `users` | `ProfileDto`: displayName, educationLevel, subjects, explanationStyle, urlAvt, level, currentStreak, longestStreak | Có | email, role, status, total_xp |
| `conversation` | `conversations` + `conversation_summary` | `ConversationDto` (+ `summary`) | Có: title, subject, isFavorite, summary | — |
| `message` | `messages` | `MessageDto` (`conversationUid`, sender, content, imageUrl, bookmark, requestId, createdAt) | Có: bookmark | — |
| `game` | `games` + `quizzes` + `questions` | `GameBundleDto` trọn gói; mỗi quiz, câu hỏi có `uid` riêng | Không | — |
| `attempt` | `quiz_attempts` + `quiz_answers` | `AttemptDto` (`quizUid`, score, …, `answers[]` theo `questionUid`). App chỉ gửi khi bài đã `DONE` | Có: needRemember của câu trả lời | — |
| `xp` | `xp_ledger` | `XpEntryDto` (sourceType, sourceRefUid, xpAmount) | Không | — |
| `ai_usage` | `ai_usage_logs` | `AiUsageLogDto` | Không | cost_usd |
| `user_reward` | `user_level_rewards` | `UserRewardDto` (rewardId, status, unlockedAt, claimedAt) | Có: claimed | — |
| `notification` | `notifications` | `NotificationDto`. Server tạo; app chỉ gửi lên `isRead` | Có: isRead | mọi field trừ `isRead` |
| `feedback` | `feedback` | `FeedbackDto` (category, content, status, adminNote) | Không (phía app) | status, adminNote |

**Thứ tự cha → con** (app gửi và pull theo đúng thứ tự này): `profile → conversation → message → game → attempt → xp → ai_usage → user_reward → notification → feedback`.

### 5.4 `POST /sync/push` — nhận backup

```json
// Request: tối đa 100 mục, cha đứng trước con
{ "changes": [
    { "entity": "conversation", "uid": "4f1c…", "rowVersion": 3, "deleted": false,
      "data": { "title": "Phương trình bậc 2", "subject": "MATH", "isFavorite": false,
                "summary": "…", "createdAt": "2026-11-15T08:00:00Z", "updatedAt": "2026-11-15T08:05:00Z" } },
    { "entity": "message", "uid": "9a77…", "rowVersion": 1, "deleted": false,
      "data": { "conversationUid": "4f1c…", "sender": "user", "content": "Giải x² − 5x + 6 = 0",
                "imageUrl": null, "bookmark": false, "requestId": "c0de…", "createdAt": "2026-11-15T08:00:00Z" } } ] }

// Response.data: 1 kết quả cho mỗi mục
{ "results": [
    { "entity": "conversation", "uid": "4f1c…", "status": "APPLIED",  "errorCode": null },
    { "entity": "message",      "uid": "9a77…", "status": "APPLIED",  "errorCode": null } ] }
```

| `status` | Nghĩa | App làm (`06`, Mục 8.2) |
|---|---|---|
| `APPLIED` | Đã thêm hoặc cập nhật | Xóa dòng Outbox, trừ khi bản ghi vừa được sửa tiếp |
| `IGNORED` | Server đã có bản bằng hoặc mới hơn (gửi lại sau khi rớt phản hồi, hoặc máy khác sửa sau) | Như `APPLIED`; nếu có bản mới hơn thì nó sẽ về qua pull |
| `RETRY` | Lỗi tạm: chưa có bản ghi cha (`PARENT_MISSING`) hoặc lỗi riêng của mục (`SERVER_ERROR`) | Giữ dòng chờ, gửi lại lượt sau |
| `REJECTED` | Dữ liệu sai (`VALIDATION_ERROR`) hoặc không thuộc user (`FORBIDDEN`) | Dòng Outbox `FAILED`, hiện "Báo lỗi"; không tự gửi lại |

Quy tắc của server:

1. Xử lý **theo thứ tự gửi**; mỗi mục là **1 transaction riêng** qua `ExecuteForUserAsync`, nên một mục lỗi không ảnh hưởng mục khác.
2. Tìm bản ghi theo `uid`:
   - chưa có ⇒ thêm mới, gắn `user_id = CurrentUserId` ⇒ `APPLIED`
   - có nhưng thuộc user khác ⇒ `REJECTED` + `FORBIDDEN`
   - có, `rowVersion` gửi lên **lớn hơn** bản đang lưu ⇒ cập nhật **field app sở hữu** ⇒ `APPLIED`
   - các trường hợp còn lại ⇒ `IGNORED`
3. Bản ghi con tìm cha theo `…Uid` (`conversationUid`, `quizUid`, `questionUid`). Cha chưa có ⇒ `RETRY` + `PARENT_MISSING`; cha thuộc user khác ⇒ `REJECTED` + `FORBIDDEN`.
4. `notification`: chỉ nhận `isRead`, và chỉ với thông báo của chính user. `feedback`: bỏ qua `status`, `adminNote` mà app gửi lên.
5. Nhận `xp` ⇒ cập nhật `users.total_xp = SUM(xp_ledger)` trong cùng transaction.
6. Xử lý xong cả request (kể cả khi trả 400) ⇒ ghi **1 dòng `sync_logs`**: số mục theo từng `status` + danh sách mục `RETRY` / `REJECTED` kèm `errorCode`.

**`sync_logs` — nhật ký push, chỉ để xem:**
- Admin tra cứu ở trang chi tiết user: lần backup gần nhất, mục nào bị từ chối và vì sao.
- **Không** dùng để chặn ghi trùng; việc đó do `uid` + `rowVersion` lo (S2, S3). App không có bảng này và không đọc nó.
- Ghi trong transaction riêng sau khi xử lý xong; ghi log lỗi thì request vẫn trả kết quả bình thường.
- Giữ 30 ngày; `SyncLogCleanupJob` (Hangfire, mỗi ngày) xóa dòng cũ hơn. Cột của bảng: `10_Co_So_Du_Lieu.md`, Mục 2.

### 5.5 `GET /sync/pull` — trả lại dữ liệu đã backup

```json
// GET /api/v1/sync/pull?entity=message&after=1520&limit=200
{ "items": [
    { "uid": "9a77…", "rowVersion": 2, "deleted": false, "seq": 1533,
      "data": { "conversationUid": "4f1c…", "sender": "user", "content": "…", "bookmark": true, "…": "…" } } ],
  "nextAfter": 1533, "hasMore": false }
```

1. `entity` bắt buộc. `after` = `nextAfter` của lần pull trước **cùng loại**; máy mới đăng nhập thì `after = 0`. `limit` ≤ 200 (mặc định 200).
2. Trả bản ghi của `CurrentUserId` có `sync_seq > after`, xếp `sync_seq` tăng dần, **gồm cả bản ghi đã xóa** (`deleted: true`). `conversation`, `game`, `attempt` trả kèm bảng con.
3. `notification`: chỉ thông báo đã `sent`. `ai_usage`: chỉ 2 ngày gần nhất (đủ để app tính quota sau khi cài lại).
4. `hasMore = true` ⇒ app gọi tiếp với `after = nextAfter`.
5. Dữ liệu app vừa push cũng có trong pull. App áp dụng theo `uid` + `rowVersion` nên nhận lại không sao.

### 5.6 Pull không sót — khóa theo user

`sync_seq` được cấp lúc **ghi**, không phải lúc **commit**. Nếu 2 transaction của cùng 1 user chạy song song, transaction lấy seq nhỏ có thể commit sau. Khi đó app đã pull qua seq lớn hơn và bỏ sót bản ghi kia mãi mãi. Cách chặn:

- Mọi lệnh ghi vào dữ liệu của 1 user (push của app, `FeedbackService` khi Admin sửa, `NotificationService` khi gửi thông báo) chạy qua `unitOfWork.ExecuteForUserAsync(userId, action)`: mở transaction ⇒ `SELECT pg_advisory_xact_lock(userId)` ⇒ ghi ⇒ commit. Các lệnh ghi của cùng 1 user vì vậy chạy lần lượt, `sync_seq` tăng đúng thứ tự commit.
- `sync_seq` gán bằng trigger trong `Scripts/03_sync_seq.sql`: `BEFORE INSERT OR UPDATE ⇒ NEW.sync_seq := nextval('sync_seq')`. Code C# không phải tự gán.
- Admin gửi thông báo cho nhiều user ⇒ mỗi user 1 transaction ngắn, không khóa nhiều user cùng lúc.

### 5.7 `GET /config` — cấu hình + mốc dữ liệu

App gọi ở đầu **mỗi** lượt đồng bộ, nên endpoint này trả luôn 2 thứ: cấu hình (nếu đã đổi) và **`latestSeq`** — `sync_seq` lớn nhất của từng loại dữ liệu của user. Nhờ vậy lượt đồng bộ không có gì mới chỉ tốn **1 request**, không cần API kiểm tra riêng.

```json
// GET /api/v1/config?version=12
{ "changed": true, "version": 13,
  "settings": { "quota.chat_per_day": 30, "game.max_questions": 20, "prompt.chat": "…",
                "ai.primary_model": "…", "ai.gemini_api_key": "…" },
  "rewards":  [ { "rewardId": 1, "levelRequired": 2, "rewardName": "Avatar Cú mèo",
                  "rewardType": "avatar", "rewardValue": "owl" } ],
  "latestSeq": { "profile": 120, "conversation": 1490, "message": 1533, "game": 0, "attempt": 0,
                 "xp": 1530, "ai_usage": 1531, "user_reward": 0, "notification": 1544, "feedback": 980 } }

// App đã có bản 13 ⇒ { "changed": false, "version": 13, "latestSeq": { … } }
```

**`version` — tự tăng bằng trigger.** `version` là setting `config.version`. Trigger trong `Scripts/03_sync_seq.sql` tăng nó mỗi khi `app_settings` hoặc `level_rewards` thay đổi, dù sửa từ Web Admin, Supabase Dashboard hay script SQL. `SettingService` **không** tự cộng.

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
```

**`latestSeq` — chỉ là gợi ý.**
- `SettingService` lấy bằng 10 truy vấn `MAX(sync_seq) WHERE user_id = @userId` (có chỉ mục `(user_id, sync_seq)`, rất nhẹ); loại chưa có dữ liệu ⇒ `0`.
- App chỉ pull loại nào có `latestSeq` **lớn hơn** con trỏ đã lưu (`06`, Mục 8.2). Con trỏ vẫn chỉ được lưu sau khi pull xong, nên `latestSeq` có lệch thì cùng lắm pull thừa 1 lần trả rỗng, không mất dữ liệu.

**Phạm vi:**
- Chỉ trả các khóa app được đọc: `quota.*`, `game.*`, `xp.*`, `ai.*`, `prompt.*`, `abuse.*` (danh sách khóa ở `06`, Mục 6.1).
- Danh mục reward (`level_rewards`) đi kèm cấu hình vì là dữ liệu chung do Admin quản lý, không thuộc riêng user nào.
- Admin đổi cấu hình thì server **không** gửi FCM; mọi máy áp dụng từ lượt đồng bộ kế (mở app, có dữ liệu mới, kéo làm mới).

### 5.8 `PUT /me/fcm-token` và `GET /leaderboard`

| Endpoint | Request / Response | Ghi chú |
|---|---|---|
| `PUT /me/fcm-token` | `{ "fcmToken": "…" }` ⇒ không có `data` | Ghi `users.fcm_token`; gửi lại cùng token không sao |
| `GET /leaderboard` | `LeaderboardDto`: top 50 tuần + hạng của tôi | Tính từ `xp_ledger` đã backup; app hiện ngay, không lưu Room |

### 5.9 Endpoint đã bỏ

Bản v1: `PATCH /me` · `POST /conversations`, `/conversations/check-duplicate`, `/conversations/{id}/messages`, `…/improve` · `POST /uploads` · `/history/*` · `POST /games`, `GET /games/{id}` · `/progress/*` · `GET /gamification/me` · `POST /rewards/{id}/claim` · `PATCH /notifications/*` · `POST /feedback`.

Bản v2: `GET /me` · `GET /conversations`, `/conversations/{id}/messages` · `GET /games` · `GET /sync/attempts`, `/sync/xp` · `GET /rewards` · `GET /notifications` · `GET /feedback` ⇒ gộp vào `GET /sync/pull` · `POST /sync` ⇒ `POST /sync/push` · `GET /sync/status` ⇒ `version` + `latestSeq` của `GET /config`.

---

## 6. Web Admin — `Controllers/Web` (giữ nguyên)

Route mặc định `{controller=Login}/{action=Index}/{id?}`. Số liệu lấy từ **dữ liệu app đã backup**.

| Controller | Action | Chức năng | Service |
|---|---|---|---|
| `LoginController` | `Index` [GET/POST] · `Logout` | Đăng nhập Admin ⇒ Cookie | `AuthService` |
| `DashboardController` | `Index` · `ChartData` | ADM01 | `DashboardService` |
| `UserController` | `Index` · `Details` · `ChangeStatus` | ADM02 (khóa / mở khóa); `Details` có thêm mục "Lịch sử đồng bộ" (đọc `sync_logs`) | `UserManagementService` |
| `AiUsageController` | `Index` · `Errors` · `Quota` | ADM03.01–03.04 | `AiUsageService` |
| `SettingController` | `Index` · `Save` | ADM03.03, ADM03.05: quota, prompt, model và khóa AI | `SettingService` |
| `NotificationController` | `Index` · `Create` · `Edit` · `Delete` · `Details` | ADM04.01–04.05 | `NotificationService` |
| `FeedbackController` | `Index` · `Details` · `Update` | ADM04.06–04.11 | `FeedbackService` |
| `ReportController` | `Index` · `Export` (CSV) | ADM05 | `ReportService` |

---

## 7. Services và Repositories

| Service | Việc | Gọi từ |
|---|---|---|
| `AuthService` | Admin đăng nhập qua Supabase Auth; tra `auth_user_id` ⇒ user cho JWT của app | `LoginController`, `UserClaimsTransformation` |
| `SettingService` | Đọc / sửa `app_settings` và danh mục reward (`config.version` do trigger tự tăng); gom dữ liệu cho `GET /config`: cấu hình khi `version` khác + `latestSeq` của user | `ConfigApiController`, `SettingController` |
| `AccountService` | Lưu FCM token | `AccountApiController` |
| **`SyncService`** | **Điều phối push / pull**: kiểm khung request, chọn `ISyncHandler` theo `entity`, chạy mỗi mục trong `ExecuteForUserAsync`; xong push thì ghi 1 dòng `sync_logs` · dọn log cũ | `SyncApiController`, `SyncLogCleanupJob` |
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

```
SyncApiController.Push(SyncPushRequestDto) ─► SyncService.PushAsync(userId, dto)
  kiểm khung: 1–100 mục, entity hợp lệ                        ─ sai ⇒ HTTP 400 VALIDATION_ERROR
  với từng mục (theo thứ tự gửi):
    handler = handlers[change.entity]
    unitOfWork.ExecuteForUserAsync(userId):                    ─ transaction + pg_advisory_xact_lock(userId)
       1. Đọc `data`, kiểm tra                                 ─ sai ⇒ REJECTED + VALIDATION_ERROR
       2. handler.ApplyAsync(userId, change):
            repo.GetByUidAsync(uid)    ─ của user khác ⇒ REJECTED + FORBIDDEN
            tìm cha theo …Uid          ─ chưa có ⇒ RETRY + PARENT_MISSING · của user khác ⇒ REJECTED + FORBIDDEN
            chưa có ⇒ thêm · rowVersion lớn hơn ⇒ cập nhật field app sở hữu · còn lại ⇒ IGNORED
       3. SaveChangesAsync()                                   ─ trigger gán sync_seq
    lỗi không lường trước ở 1 mục ⇒ rollback mục đó ⇒ RETRY + SERVER_ERROR (mục sau vẫn chạy)
  syncLogRepo.AddAsync(...) + SaveChangesAsync()               ─ 1 dòng sync_logs, transaction riêng (Mục 5.4);
                                                                 lỗi ghi log ⇒ chỉ ghi ILogger, vẫn trả kết quả
  return SyncPushResultDto { results }

SyncApiController.Pull(entity, after, limit) ─► SyncService.PullAsync ─► handlers[entity].PullAsync(userId, after, limit)
  repo.GetChangedAsync: WHERE user_id = @userId AND sync_seq > @after ORDER BY sync_seq LIMIT @limit + 1
  ─► items (lấy limit dòng đầu) · nextAfter = seq của dòng cuối · hasMore = có dòng thứ limit + 1
```

```csharp
// Interfaces/Sync/ISyncHandler.cs
public interface ISyncHandler
{
    string Entity { get; }                                                     // "message", "feedback"…
    Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change);
    Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit);
}
// Program.cs: builder.Services.AddScoped<ISyncHandler, MessageSyncHandler>();  (1 dòng / handler)
// SyncService nhận IEnumerable<ISyncHandler> rồi gom thành Dictionary theo Entity
```

**Thêm một loại dữ liệu đồng bộ mới:** thêm 4 cột `uid`, `row_version`, `sync_seq`, `is_deleted` + gắn trigger ⇒ DTO trong `Records/` ⇒ 1 lớp `ISyncHandler` ⇒ 1 dòng `AddScoped`. **Không** sửa `SyncService`, không thêm endpoint.

### 9.3 Thứ tự làm

| Giai đoạn | Làm theo thứ tự | Kiểm tra được |
|---|---|---|
| **0. Khung** | Tạo project MVC .NET 10 ⇒ tạo đủ thư mục Mục 3 ⇒ đưa CoreUI vào `wwwroot/mentor` ⇒ `_LayoutAdmin` + Partials | Trang trắng có sidebar |
| **1. Database** | 16 Entity (bảng đồng bộ có `uid`, `row_version`, `sync_seq`, `is_deleted`) ⇒ `MentorDbContext` ⇒ migration ⇒ chạy `Scripts/01`, `02`, `03` trên Supabase | Thấy các bảng, dữ liệu `app_settings` mặc định; sửa 1 dòng thì `sync_seq` tăng; sửa `app_settings` trong Supabase Dashboard thì `config.version` tăng |
| **2. Nền tảng** | `AppConstants` ⇒ `AppException` ⇒ `ApiResponse` ⇒ `UnitOfWork` (+ `ExecuteForUserAsync`) ⇒ `ApiExceptionHandler` | Lỗi ở `/api/*` trả đúng khung JSON |
| **3. Xác thực** | JwtBearer + Cookie trong `Program.cs` ⇒ `UserClaimsTransformation` ⇒ 2 policy ⇒ `ApiBaseController`, `AdminBaseController` ⇒ `SupabaseAuthClient` + `AuthService` + `LoginController` | Không token ⇒ 401; Admin đăng nhập được |
| **4. Cấu hình + tài khoản** | `SettingService` + `ConfigApiController` + `SettingController` ⇒ `AccountService` + `AccountApiController` | Admin đổi quota ⇒ `GET /config?version=<cũ>` trả `changed: true` và giá trị mới; `latestSeq` có đủ 10 loại |
| **5. Nhận backup** | DTO `Sync/`, `Records/` ⇒ `ISyncHandler` + `SyncService.PushAsync` + `SyncApiController` ⇒ `ApplyAsync` của 10 handler theo thứ tự `profile` → `feedback` | Gửi 2 lần cùng mục ⇒ lần 2 `IGNORED`, chỉ 1 bản ghi; gửi `message` khi chưa có `conversation` ⇒ `RETRY`; mỗi lần push có 1 dòng `sync_logs` |
| **6. Trả dữ liệu** | `PullAsync` của 10 handler ⇒ `GET /sync/pull` ⇒ `GamificationService` + `LeaderboardApiController` | Đăng nhập máy khác thấy lại dữ liệu; pull 2 lần liền, lần 2 không còn mục nào |
| **7. Quản trị** | `UserManagementService` (khóa user) ⇒ `FeedbackService` ⇒ `AiUsageService` ⇒ `DashboardService`, `ReportService` + Chart.js | Khóa user ⇒ API của user đó trả 403; Admin trả lời phản hồi ⇒ pull `feedback` thấy |
| **8. Thông báo** | `FcmPushSender` ⇒ `NotificationService` + `NotificationController` ⇒ `ReminderService` + `NotificationJob` + Hangfire ⇒ `SyncLogCleanupJob` | Admin hẹn giờ ⇒ đến giờ máy nhận push, pull `notification` có thông báo |

> File dùng chung (`Program.cs`, `MentorDbContext.cs`, `AppConstants.cs`): mỗi người chỉ **thêm dòng** vào khối của mình.

---

## 10. Quyết định và điểm cần chốt

**Đã chốt (v3):** bỏ bảng `sync_requests` và `SyncCleanupJob`. Chặn ghi trùng và mất cập nhật bằng `uid` + `row_version` (S1–S3), pull không sót bằng `sync_seq` + khóa theo user (S4, Mục 5.6). Server có 16 bảng nghiệp vụ + 1 bảng nhật ký `sync_logs` (chỉ để Admin xem, không chặn trùng); bảng đồng bộ thêm 4 cột ⇒ cần cập nhật `ERD_UML/01_erd.puml`.

| # | Điểm còn mở | Đang đề xuất |
|---|---|---|
| 1 | Hai máy cùng sửa 1 bản ghi khi offline | `rowVersion` lớn hơn thắng; bằng nhau thì bản đến server trước được giữ, máy kia nhận lại bản đó khi pull ⇒ 2 máy luôn về cùng dữ liệu. Máy đến sau mất thay đổi ở field đó — chấp nhận ở MVP vì field sửa được ít (hồ sơ, bookmark, yêu thích, đã đọc). XP không bị ảnh hưởng vì là các dòng `xp_ledger` riêng |
| 2 | Khóa AI trả về cho mọi user đã đăng nhập qua `GET /config` | Chấp nhận ở MVP; dùng khóa có hạn mức chi tiêu, Admin đổi khóa ở trang Setting |
| 3 | Server tin điểm, XP, quota do app gửi | Chấp nhận ở MVP; Admin theo dõi qua trang AI Usage, User và khóa tài khoản bất thường |
| 4 | Nhắc ôn, tổng kết (F38–F41) | Giữ ở server (Hangfire + FCM), tính từ dữ liệu đã backup |
| 5 | Tệp ảnh / PDF | App upload thẳng lên Supabase Storage theo đường dẫn cố định `<authUid>/<messageUid>.<đuôi>` (upload lại không tạo tệp thừa); server chỉ lưu đường dẫn. Cần đặt quyền bucket để user chỉ đọc / ghi thư mục của mình |
| 6 | Bản ghi đánh dấu xóa (`is_deleted`) giữ bao lâu? | Giữ luôn ở MVP (MVP chưa có thao tác xóa). Khi có, chỉ xóa hẳn sau 90 ngày và app nào chưa đồng bộ quá 90 ngày thì khôi phục lại từ đầu (`after = 0`) |
