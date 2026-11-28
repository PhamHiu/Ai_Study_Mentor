# TỔNG QUAN HỆ THỐNG — AI STUDY MENTOR

| | |
|---|---|
| **Mục đích** | Bản đồ "nhìn 1 lần là hiểu" cho người mới: hệ thống có mấy phần, mỗi phần nằm ở thư mục nào, và các phần **nối với nhau qua API ở đâu** |
| **Kiến trúc** | **App-first**: app gọi AI và dịch vụ ngoài trực tiếp, mọi dữ liệu ghi **Room trước** rồi mới đồng bộ. Server chỉ **nhận backup** và **cấp cấu hình** |
| **Căn cứ** | `06_Cau_Truc_Android_MVVM.md` · `05_Cau_Truc_Backend_WebAdmin.md` (API v3: 5 endpoint). SDD v0.8 còn ghi kiến trúc cũ — xem `06`, Mục 15 |
| **Đọc tiếp** | `05` (Backend + Web Admin; **hợp đồng API ở Mục 5**) · `06` (Android; **đồng bộ ở Mục 8**) · `07_De_Xuat_Bang_Room_Android.md` (các bảng Room) |
| **Bản trước** | `_backup/00_System_Overview_v1.md` (server gọi AI, chấm lại bài, 4 nhóm API Pull / Push / Status / Tích hợp) |

> Các sơ đồ dưới đây vẽ bằng ký tự, hãy xem bằng font **monospace** (VS Code, Visual Studio, Android Studio, GitHub đều hiển thị đúng).

---

## 1. Hệ thống gồm những gì?

Toàn bộ hệ thống chỉ có **2 project code**:

| Project | Mở bằng IDE | Người dùng | Bên trong có gì |
|---|---|---|---|
| **Android App** | Android Studio | Student | Giao diện Student **+ toàn bộ nghiệp vụ của Student**: gọi AI (nhà cung cấp do Admin cấu hình qua `ai.*`, hiện DeepSeek / ChatGPT qua Vilao), chấm bài, cộng XP, kiểm tra quota · **Room là dữ liệu chính** · Outbox + `SyncWorker` backup lên server |
| **ASP.NET Core Solution** (.NET 10) | Visual Studio / Rider | Admin (giao diện) · Android App (API) | **Web Admin MVC** (chỉ Admin) **+** **Web API** cho Android: **kho backup** + **cấp cấu hình** **+** job Hangfire gửi thông báo |

- Student **không có** giao diện web — Student chỉ dùng Android App.
- Backend chỉ có **một**, nằm trong **1 project ASP.NET Core MVC `AIStudyMentor`** (tổ chức theo mẫu SIMS — OD-17), phục vụ **cả** Android App lẫn Web Admin.
- Android (Kotlin) và Backend (C#) **không dùng chung code** — chỉ nói chuyện với nhau qua **API** (5 endpoint, Mục 3.1).
- Server **tin dữ liệu app gửi**: không gọi AI, không chấm lại, không tính lại XP. Admin theo dõi qua dữ liệu đã backup.

---

## 2. Sơ đồ tổng thể

```
           STUDENT                                           ADMIN
              │                                                │
              ▼                                                ▼
┌───────────────────────────┐            ┌──────────────────────────────────────────┐
│ ANDROID APP               │            │ ASP.NET CORE SOLUTION (1 host)           │
│ Android Studio · Kotlin   │            │ Visual Studio · C# · .NET 10             │
│                           │            │  ┌────────────────────────────────────┐  │
│ • Giao diện Student       │            │  │ WEB ADMIN — MVC (Razor, chỉ Admin) │  │
│ • UseCase: gọi AI, chấm   │            │  └─────────────────┬──────────────────┘  │
│   bài, XP, quota          │            │  (B) cookie       │ gọi Service trực tiếp│
│ • Room = DỮ LIỆU CHÍNH    │ (A)/api/v1 │  ┌─────────────────▼──────────────────┐  │
│ • Outbox + SyncWorker     ├───────────►│  │ BACKEND: KHO BACKUP + CẤU HÌNH     │  │
│                           │ HTTPS + JWT│  │ Controller → Service → Repository  │  │
│                           │ config ·   │  │ (C) Hangfire job ──► Service       │  │
│                           │ push · pull│  └─────────────────┬──────────────────┘  │
└──┬────────┬────────┬──────┘            └────────────────────┼─────────────────────┘
   │ (D)    │ (F)    │ (G)                                    │
   ▼        ▼        ▼                                        ▼
┌────────┐┌────────┐┌────────┐               ┌──────────────────────────────────────┐
│Supabase││AI      ││Supabase│               │ PostgreSQL (Supabase) — bản sao lưu  │
│Auth    ││provider││Storage │               │ Supabase Auth (Admin đăng nhập)      │
└────────┘└────────┘└────────┘               │ FCM ──(E) push──► Android App        │
                                             └──────────────────────────────────────┘
```

**Cách đọc:** mũi tên là chiều gửi yêu cầu. Các ký hiệu **(A)…(G)** là **điểm nối**, giải thích ở Mục 3.
- App gọi **thẳng** Supabase Auth (D), nhà cung cấp AI (F), Supabase Storage (G) — không qua server.
- **(C)** là job định kỳ **Hangfire chạy ngay trong backend** (nhắc ôn, tổng kết, gửi thông báo đã lên lịch…) — không đi qua HTTP.

---

## 3. Các điểm nối

| Mã | Từ → Đến | Đường dẫn | Xác thực | File phía gửi | File phía nhận |
|---|---|---|---|---|---|
| **(A)** | Android App → Backend | `/api/v1/*` — 5 endpoint (Mục 3.1) | `Authorization: Bearer <token Supabase>` | `data/remote/api/*Api.kt` (Retrofit) — chỉ `ISyncRepository` (+ `LeaderboardApi`) gọi | `Controllers/Api/*ApiController.cs` |
| **(B)** | Trình duyệt Admin → Web Admin | `/Login`, `/Dashboard`, `/User`… (MVC, form POST, AJAX lấy dữ liệu biểu đồ) | Cookie đăng nhập ASP.NET + Policy `Admin` (`role = admin`) | `Views/**/*.cshtml` (layout CoreUI ở `wwwroot/mentor/`), `wwwroot/js/dashboard.js`, `report.js` | `Controllers/Web/*Controller.cs` |
| **(C)** | Hangfire → Service | Gọi hàm trong cùng process (không HTTP) | Không cần — chạy nội bộ; dashboard `/hangfire` mặc định chỉ mở trên máy local | Cấu hình Hangfire trong `Program.cs` | `Jobs/NotificationJob.cs` → `ReminderService` → `NotificationService` |
| **(D)** | Android App → Supabase Auth | SDK `supabase-kt` (không qua Backend) | Email + mật khẩu, 2FA | `AuthRepositoryImpl` (`data/remote/integration/`: `AuthInterceptor`, `SecureSessionManager` lưu session mã hóa) | Supabase (Backend chỉ **xác minh** token: `AddJwtBearer` trong `Program.cs` + `Helpers/UserClaimsTransformation.cs`) |
| **(E)** | Backend → FCM → Android App | Push notification — báo app **đồng bộ** để lấy thông báo / trả lời phản hồi mới | Service account Firebase (chỉ ở server) | `Integrations/FcmPushSender.cs` | `data/remote/integration/fcm/AppFirebaseMessagingService.kt` ⇒ hiển thị + `SyncScheduler.enqueue()` |
| **(F)** | Android App → nhà cung cấp AI (chuẩn OpenAI) | REST, OkHttp riêng (không gắn token Supabase) | Provider, URL, model, khóa AI lấy từ cấu hình server (`GET /config`, khóa `ai.<vị trí>_*`), lưu trong Room mã hóa | `data/remote/integration/ai/AiGateway.kt` — chỉ `AiRepositoryImpl` gọi | Nhà cung cấp AI (hiện Vilao) |
| **(G)** | Android App → Supabase Storage | SDK `storage-kt`, đường dẫn `<authUid>/<messageUid>.<đuôi>` | Token Supabase; quyền bucket: user chỉ ghi / đọc thư mục của mình | `data/remote/integration/storage/StorageClient.kt` — `SyncWorker` upload trước khi backup tin nhắn | Supabase Storage (server chỉ lưu đường dẫn) |

**Ghi nhớ:** Android App **không bao giờ** gọi thẳng PostgreSQL. Dữ liệu của user lên / xuống server **chỉ qua 2 cổng** `POST /sync/push` và `GET /sync/pull` của **(A)**.

### 3.1 API giữa app và server — 5 endpoint

Chi tiết hợp đồng (JSON, mã lỗi, quy tắc): `05`, Mục 5. Tên Api ở app trùng tên controller ở server.

| Api ở app (`data/remote/api/`) | Controller (`Controllers/Api/`) | Endpoint | Dùng để |
|---|---|---|---|
| `ConfigApi` | `ConfigApiController` | `GET /config?version=` | **Mỗi lần đăng nhập** tải đủ cấu hình (setting, prompt, quota, khóa AI, danh mục reward); đầu mỗi lượt đồng bộ chỉ tải khi `version` đổi + trả `latestSeq` để biết loại dữ liệu nào cần pull |
| `SyncApi` | `SyncApiController` | `POST /sync/push` | **Backup**: gửi snapshot các bản ghi trong Outbox (≤ 100 mục / lần) |
| | | `GET /sync/pull?entity=&after=` | **Khôi phục** khi đổi máy · nhận thông báo, trả lời phản hồi của Admin |
| `AccountApi` | `AccountApiController` | `PUT /me/fcm-token` | Lưu FCM token |
| `LeaderboardApi` | `LeaderboardApiController` | `GET /leaderboard` | Bảng xếp hạng tuần — cần mạng, app không lưu Room |

**Vì sao gửi lại không sai, không mất dữ liệu** (`05` Mục 5.1 · `06` Mục 6.1, 8):

| Cơ chế | Tác dụng |
|---|---|
| Mỗi bản ghi có **`uid`** (UUID app sinh lúc tạo), dùng chung Room ⇄ API ⇄ PostgreSQL | Không phải đổi id; con gửi cùng lô với cha |
| Push gửi **snapshot + `rowVersion`**; server chỉ ghi khi `rowVersion` mới lớn hơn | Gửi lại sau khi rớt phản hồi không tạo bản ghi trùng; không cần bảng nhớ `requestId` |
| Outbox **1 dòng / bản ghi**, chỉ xóa khi không có bản sửa mới hơn | Sửa trong lúc đang gửi không bị mất |
| Pull theo con trỏ **`sync_seq`**; ghi dữ liệu của 1 user luôn lấy khóa theo user | Pull đủ, không sót, không phụ thuộc giờ máy |
| Room chỉ bị xóa khi đổi tài khoản hoặc người dùng xác nhận đăng xuất | 401, 403, hết phiên không làm mất dữ liệu chưa backup |

`SyncWorker` chạy theo thứ tự **Cấu hình → Hỏi AI (câu chờ) → Push → Pull**.

---

## 4. Bên trong Android App — MVVM

Gốc mã nguồn: `app/src/main/java/com/aistudymentor/`

```
 ┌─────────────────────────────────────────────────────────────┐
 │ VIEW         ui/<nhóm>/XxxFragment.kt + res/layout/*.xml    │
 │ Hiển thị dữ liệu và nhận thao tác. KHÔNG chứa logic.        │
 └──────────────┬─────────────────────────────▲────────────────┘
                │ sự kiện (bấm, nhập)         │ UiState (StateFlow)
                ▼                             │
 ┌────────────────────────────────────────────┴────────────────┐
 │ VIEWMODEL    ui/<nhóm>/XxxViewModel.kt                      │
 │ Giữ trạng thái màn hình, chỉ gọi UseCase.                   │
 └──────────────┬──────────────────────────────────────────────┘
                ▼
 ┌─────────────────────────────────────────────────────────────┐
 │ USECASE      usecase/<nhóm>/<Động từ><Đối tượng>UseCase.kt  │
 │ Luật nghiệp vụ: quota, gọi AI, chấm bài, XP, kiểm tra trùng │
 └──────────────┬──────────────────────────────────────────────┘
                ▼  Hilt (di/RepositoryModule) nối I<Nhóm>Repository → Impl
 ┌─────────────────────────────────────────────────────────────┐
 │ REPOSITORY   data/repository/XxxRepositoryImpl.kt           │
 │ GHI ROOM TRƯỚC (+ Outbox cùng transaction) rồi hẹn đồng bộ  │
 └──────┬───────────────┬───────────────┬───────────────┬──────┘
        ▼               ▼               ▼               ▼
 ┌─────────────┐ ┌─────────────┐ ┌─────────────┐ ┌─────────────┐
 │ data/local  │ │ integration │ │ data/remote │ │ sync/       │
 │ Room + Dao  │ │ AI · Auth · │ │ /api  4 Api │ │ SyncWorker  │
 │ + Outbox    │ │ Storage·FCM │ │ (Retrofit)  │ │ + Scheduler │
 └─────────────┘ └──────┬──────┘ └──────┬──────┘ └──────┬──────┘
   bản chính             │               │               │
                         ▼               ▼               ▼
             (D)(F)(G) gọi thẳng   (A) /api/v1/*   chạy ISyncRepository:
             dịch vụ ngoài         → Backend       config · push · pull
```

**Thư mục hỗ trợ (không thuộc tầng nào ở trên):**

| Thư mục | Vai trò |
|---|---|
| `utils/` | Dùng chung: `AppResult`, `safeApiCall`, `UiState`, `SecureStorage`, `NetworkMonitor`, `QuizGrader`, `LevelCalculator`, `AppConstants`… (không chứa màn hình) |
| `di/` | Hilt module — nơi "lắp ráp": `AppModule` (Retrofit, 4 Api, Room, Dao…) và `RepositoryModule` (nối `I<Nhóm>Repository` với Impl + 10 `ISyncHandler`) |
| `data/repository/sync/` | 10 `<Loại>SyncHandler`: chuyển Room ⇄ DTO khi push / pull, chỉ `SyncRepositoryImpl` dùng |
| `sync/` | `SyncWorker`, `SyncScheduler` — đồng bộ nền (Cấu hình → Hỏi AI → Push → Pull) |
| `notification/` | Hiển thị thông báo (`NotificationHelper`); nhận push FCM nằm ở `data/remote/integration/fcm/` — điểm nối **(E)** |
| `res/` | Layout XML, navigation, string, theme |

**Các luật bắt buộc** (đủ 7 luật ở `06` Mục 2.2):
1. Chỉ gọi **từ trên xuống**: Fragment → ViewModel → UseCase → Repository → Api/Dao/Integration. Không gọi ngược.
2. Fragment chỉ nói chuyện với ViewModel của nó; ViewModel **chỉ gọi UseCase** (mọi màn hình đều qua UseCase) và không giữ View/Context.
3. **Chỉ Repository** dùng Api, Dao, `integration/`, `SyncScheduler`; UseCase chỉ gọi Repository qua interface `I<Nhóm>Repository`.
4. **Ghi Room trước, đồng bộ sau**: thao tác của user xong ngay khi Room ghi xong; UI luôn đọc Room (Flow); `SyncWorker` backup ở nền. Mất mạng vẫn dùng được gần hết chức năng.
5. Mọi lệnh gọi mạng trả về `AppResult`; khóa AI **không** nằm trong mã nguồn (lấy từ `GET /config`, lưu trong Room mã hóa SQLCipher).

---

## 5. Bên trong project ASP.NET Core — Web Admin MVC + Web API

Web Admin và Web API chạy trong cùng project `Server_Web_Ai_Study_Mentor/` trên .NET 10. Khi quản trị viên mở trang quản lý người dùng, MVC Controller gọi Service. Service lấy dữ liệu qua Repository và EF Core (Npgsql) từ PostgreSQL trên Supabase. Controller chuyển kết quả cho Razor View để tạo HTML trả về trình duyệt.

```
┌──────────────────────────────────┐   ┌──────────────────────────────────┐
│ ANDROID APP (Student)            │   │ ADMIN (trình duyệt web)          │
└────────────────┬─────────────────┘   └────────────────┬─────────────────┘
                 │ (A) /api/v1/* — 5 endpoint           │ (B) /Login, /User…
                 ▼                                      ▼
┌─────────────────────────────────┐   ┌──────────────────────────────────────────────┐
│ API CONTROLLERS  Controllers/Api│   │ VIEW   Views/**/*.cshtml                     │
│ Config · Sync · Account ·       │   │        (Razor + CSS + JavaScript)            │
│ Leaderboard  → JSON             │   │            ▲ ViewModel (Models/)             │
│ (bọc trong ApiResponse)         │   │ CONTROLLER Controllers/Web/*Controller.cs    │
│                                 │   │        trả View() / JsonResult (biểu đồ)     │
└────────────────┬────────────────┘   └────────────────┬─────────────────────────────┘
                 │   Helpers/: lỗi · claims · hằng số    Jobs/NotificationJob (C)
                 ▼                                      ▼
┌─────────────────────────────────────────────────────────────────────────┐
│ SERVICE LAYER   Services/*Service.cs  (qua Interfaces/Services)         │
│ Cho App: nhận backup, trả dữ liệu, cấu hình, xếp hạng                   │
│ Cho Admin: quản lý user, setting, thông báo, phản hồi, báo cáo          │
└──────────┬────────────────────────┬────────────────────────┬────────────┘
           ▼                        ▼                        ▼
┌──────────────────────┐ ┌──────────────────────┐ ┌──────────────────────┐
│ REPOSITORY           │ │ SYNC HANDLERS        │ │ INTEGRATIONS         │
│ Repositories/        │ │ Services/Sync/       │ │ Integrations/        │
│ + MentorDB/ (EF Core │ │ Handlers/ (10 lớp,   │ │ Supabase Auth (Admin)│
│ MentorDbContext)     │ │ 1 lớp / 1 loại)      │ │ · FCM                │
└──────────┬───────────┘ └──────────┬───────────┘ └──────────┬───────────┘
           ▼                        │ dùng Repository        ▼
      PostgreSQL  ◄─────────────────┘                  Supabase · FCM
```

**Ranh giới quan trọng:**

| Phần | Vị trí | Chạy ở đâu |
|---|---|---|
| Giao diện Web Admin | `Views/`, `wwwroot/` (CoreUI ở `wwwroot/mentor/`) | Server render HTML → trình duyệt của Admin (chỉ HTML/CSS/JS, **không** có secret) |
| Toàn bộ code C# (Controller, Service, Repository, Integrations) | `AIStudyMentor/*` | Server — giữ secret của DB, Firebase, Supabase (User Secrets, không commit) |
| Khóa và model AI | Bảng `app_settings` (Admin nhập ở trang Setting) | Server **không** dùng; app nhận qua `GET /config` rồi gọi AI trực tiếp |

- MVC Controller của Admin **gọi Service trực tiếp** trong cùng process (không có REST `/api/admin/*`); View **không** truy vấn DB.
- Controller không bao giờ dùng `MentorDbContext` trực tiếp — luôn qua Service → Repository.
- Chỉ Service được gọi Integration; Controller và Job không gọi.
- Mọi lệnh ghi vào dữ liệu của 1 user chạy qua `unitOfWork.ExecuteForUserAsync(userId, …)` (transaction + khóa theo user); trigger SQL tự gán `sync_seq` và tự tăng `config.version`.

---

## 6. So sánh MVVM (Android) và MVC (Web Admin)

| Vai trò | Android App — MVVM | Web Admin — MVC |
|---|---|---|
| **View** — hiển thị | `ui/<nhóm>/*Fragment.kt` + `res/layout/*.xml` | `Views/<Trang>/*.cshtml` + Partial View `Views/Shared/Partials/` |
| **ViewModel / Controller** — điều phối màn hình | `ui/<nhóm>/*ViewModel.kt` (StateFlow) | `Controllers/Web/*Controller.cs` (action) |
| **Model hiển thị** | `UiState` | `Models/*ViewModel.cs` |
| **Nghiệp vụ** | `usecase/` — **nghiệp vụ chính thức của Student**: gọi AI, quota, chấm bài, XP, lên cấp, kiểm tra trùng | `Services/` — nhận backup, cấp cấu hình, quản trị, thông báo |
| **Dữ liệu** | `data/repository` (Room là bản chính + Outbox; `integration/` gọi dịch vụ ngoài) | `Repositories/` → `MentorDbContext` (EF Core) — bản sao lưu |
| **Đăng ký DI** | `di/AppModule.kt`, `di/RepositoryModule.kt` (Hilt) | `Program.cs` |

---

## 7. Ví dụ luồng chạy từ đầu đến cuối

### 7.1 Học sinh làm bài Game → backup lên server

| Bước | Việc xảy ra | Ở đâu | Điểm nối |
|---|---|---|---|
| 1 | Mở màn làm bài → tạo lượt làm `IN_PROGRESS` (sinh `uid`) | `QuizPlayFragment` → `QuizPlayViewModel` → `StartQuizUseCase` → Room | — |
| 2 | Trả lời 1 câu → **chấm ngay trên máy**, hiện đúng/sai + giải thích, lưu câu trả lời | `AnswerQuestionUseCase` → `QuizGrader` (`utils/`) → Room | — (offline vẫn chạy) |
| 3 | Nộp bài → 1 transaction: lượt làm `DONE` + 1 dòng Outbox `attempt` ("Chờ đồng bộ"); **cộng XP ngay** (kết quả chính thức) | `SubmitQuizUseCase` → `GameRepositoryImpl`, `GamificationRepositoryImpl` → Room | — |
| 4 | Có mạng → **Push**: gửi bài làm + dòng XP lên | `sync/SyncWorker` → `ISyncRepository.pushOutbox()` → `SyncApi` | **(A)** `POST /api/v1/sync/push` |
| 5 | Server ghi theo `uid` + `rowVersion` (**không chấm lại, không tính lại XP**), trả `APPLIED` | `SyncApiController` → `SyncService` → `AttemptSyncHandler`, `XpSyncHandler` → PostgreSQL | — |
| 6 | App xóa dòng Outbox ⇒ icon "Đã đồng bộ"; điểm và XP không đổi | `SyncWorker` → Room → UI tự cập nhật | — |

### 7.2 Học sinh hỏi AI

| Bước | Việc xảy ra | Ở đâu | Điểm nối |
|---|---|---|---|
| 1 | Nhập câu hỏi → lưu Room (`RECEIVED`) | `ChatFragment` → `ChatViewModel` → `AskQuestionUseCase` → Room | — |
| 2 | Câu đầu của hội thoại mới → kiểm tra trùng **trên máy** (so với `conversation_summary` trong Room); trùng ⇒ popup mở hội thoại cũ | `CheckDuplicateQuestionUseCase` → `IChatRepository` (ảnh/PDF: nhờ AI đọc chữ trước) | — (text chạy offline) |
| 3 | Kiểm quota → dựng prompt → gọi AI **trực tiếp** (vị trí `primary`, lỗi ⇒ `fallback`) → ghi `ai_usage_logs` | `GetAiAnswerUseCase` → `IAiRepository` → `AiGateway` | **(F)** |
| 4 | 1 transaction Room: câu trả lời + summary + Outbox `message`, `conversation`; +5 XP → hiển thị ngay | `ChatRepositoryImpl`, `GamificationRepositoryImpl` → Room → UI | — |
| 5 | Nền: upload ảnh (nếu có) rồi backup | `SyncWorker` → `StorageClient` → `SyncApi` | **(G)** · **(A)** `POST /sync/push` |

> **Khi offline:** câu hỏi giữ `RECEIVED` (hiện "Sẽ gửi khi có mạng"); có mạng lại thì `SyncWorker` tự gọi bước 3–4 rồi backup trong cùng lượt.

### 7.3 Admin khóa tài khoản học sinh

| Bước | Việc xảy ra | Ở đâu | Điểm nối |
|---|---|---|---|
| 1 | Bấm "Khóa" ở trang chi tiết user | `Views/User/Details.cshtml` | — |
| 2 | Form POST (kèm Anti-forgery token) | `UserController.ChangeStatus(id)` | **(B)** `POST /User/ChangeStatus/{id}` |
| 3 | Cập nhật `users.status = 'locked'` | `UserManagementService` → `UserRepository` | — |
| 4 | Lượt đồng bộ kế (mở app, có dữ liệu mới…), `GET /config` ở đầu lượt bị Policy `Student` chặn **403 `ACCOUNT_LOCKED`** ⇒ app báo "Tài khoản đã bị khóa", về màn đăng nhập, **giữ Room** | `UserClaimsTransformation` + Policy (server) · `SyncWorker` bước 1 (app) | **(A)** |

### 7.4 Đồng bộ nền (Cấu hình → Hỏi AI → Push → Pull)

| Bước | Việc xảy ra | Ở đâu | Điểm nối |
|---|---|---|---|
| 1 | **Cấu hình**: tải setting nếu `version` đổi; nhận `latestSeq` của từng loại dữ liệu | `ISyncRepository.refreshConfig()` → `app_settings` | **(A)** `GET /api/v1/config?version=` |
| 2 | **Hỏi AI**: trả lời các câu `RECEIVED` (khóa AI vừa có ở bước 1) | `GetAiAnswerUseCase` | **(F)** |
| 3 | **Push**: upload tệp chờ, gửi các dòng Outbox `PENDING` (cha trước con, ≤ 100 / lô) | `ISyncRepository.pushOutbox()` | **(G)** · **(A)** `POST /api/v1/sync/push` |
| 4 | **Pull**: chỉ loại có `latestSeq` > con trỏ; áp dụng theo `uid` + `rowVersion`, giữ bản máy khi còn dòng Outbox | `ISyncRepository.pullAll()` → 10 `SyncHandler` → Room | **(A)** `GET /api/v1/sync/pull?entity=&after=` |

Khi nào chạy: mở app · có mạng lại · vừa ghi Outbox · kéo làm mới / "Đồng bộ ngay" · nhận push FCM **(E)** · đăng nhập xong.

### 7.5 Đăng nhập trên máy mới

| Bước | Việc xảy ra | Ở đâu | Điểm nối |
|---|---|---|---|
| 1 | Đăng nhập (+ 2FA) | `LoginUseCase` → `IAuthRepository` | **(D)** |
| 2 | Khác tài khoản trước trên máy ⇒ (hỏi nếu còn dữ liệu chưa backup) xóa con trỏ rồi xóa Room | `ISyncRepository.prepareForUser()` | — |
| 3 | Tải **đủ** cấu hình, rồi tải hồ sơ ⇒ vào màn hình | `ISyncRepository.loadAfterLogin()` | **(A)** `GET /config` · `GET /sync/pull?entity=profile` |
| 4 | Nền: khôi phục hội thoại, game, bài làm, XP… từ con trỏ 0 | `SyncWorker` bước Pull | **(A)** `GET /sync/pull` |

---

## 8. Muốn làm X thì mở thư mục nào?

| Muốn làm… | Android App | ASP.NET Core Solution |
|---|---|---|
| Sửa giao diện 1 màn hình | `ui/<nhóm>/` + `res/layout/` | `Views/<Trang>/` + `Models/` |
| Thêm 1 loại dữ liệu cần backup (**không** cần API mới) | Entity + Dao (`data/local/`, có `uid`) · DTO `data/remote/dto/record/` · `data/repository/sync/<Loại>SyncHandler.kt` + 1 dòng `@IntoSet` · thêm vào `AppConstants.SyncEntity` | 5 cột `uid`, `row_version`, `sync_seq`, `is_deleted`, `deleted_at` + trigger · DTO `DTOs/Records/` · `Services/Sync/Handlers/<Loại>SyncHandler.cs` + 1 dòng `AddScoped` |
| Thêm 1 API chỉ đọc online (hiếm) | `data/remote/api/<Việc>Api.kt` + DTO + hàm trong `I<Nhóm>Repository` + UseCase | `Controllers/Api/<Việc>ApiController.cs` + `DTOs/<Nhóm>/` + `Services/<Nhóm>Service.cs` |
| Sửa luật chấm bài | `utils/QuizGrader.kt` — nơi chấm **duy nhất** | — (server không chấm lại) |
| Sửa luật XP, quota | `usecase/` (`SubmitQuizUseCase`, `GetAiAnswerUseCase`…) · `IAiRepository` · `utils/LevelCalculator.kt` | Giá trị (quota, mốc level, XP) ở trang `Setting` (`app_settings`) |
| Sửa cách đồng bộ | `sync/SyncWorker.kt` + `data/repository/SyncRepositoryImpl.kt` + `data/repository/sync/` | `Services/Sync/SyncService.cs` + `Controllers/Api/SyncApiController.cs` |
| Thêm bảng / cột dữ liệu | `data/local/entity/` + `AppDatabase.kt` (tăng `version`) | `MentorDB/Entities/` + `MentorDbContext.cs` + `dotnet ef migrations add <Ten>` |
| Đăng ký DI cho lớp mới | `di/RepositoryModule.kt`, `di/AppModule.kt` | `Program.cs` |
| Sửa prompt / model / khóa AI | Cách ghép prompt: `integration/ai/AiPrompts.kt`; gọi AI: `integration/ai/` | Nội dung prompt, model, khóa: trang `Setting` (`SettingController` → `SettingService`) — app nhận ở lượt đồng bộ kế |
| Sửa push notification | `notification/` + `integration/fcm/` | `Services/NotificationService.cs` + `Integrations/FcmPushSender.cs` |
| Sửa lịch job định kỳ | — | `Jobs/NotificationJob.cs` + cấu hình Hangfire trong `Program.cs` |

---

## 9. Tóm tắt 5 điều cần nhớ

1. **2 project:** Android App (Student) và ASP.NET Core Solution (Web Admin MVC + Web API).
2. **App là nơi quyết định:** gọi AI trực tiếp, chấm bài, cộng XP, tính quota; **Room là dữ liệu chính**, ghi Room trước rồi mới đồng bộ.
3. **Server chỉ là kho backup + nguồn cấu hình** (và Web Admin, thông báo): không gọi AI, không chấm lại, tin dữ liệu app gửi.
4. **7 điểm nối (A)–(G)**; giữa app và server chỉ có **5 endpoint**, dữ liệu của user chỉ qua `POST /sync/push` và `GET /sync/pull`.
5. **Đồng bộ không mất dữ liệu nhờ `uid` + `rowVersion` + Outbox 1 dòng / bản ghi + con trỏ `sync_seq`**; hợp đồng API ở `05` Mục 5, phía app ở `06` Mục 8; tên DTO hai bên giống nhau.
