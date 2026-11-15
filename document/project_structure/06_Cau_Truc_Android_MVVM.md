# CẤU TRÚC APP ANDROID (MVVM) — AI STUDY MENTOR

| | |
|---|---|
| **Phạm vi** | App Android cho Student — F01–F47, F59, F60 (MVP nhóm 1–9) |
| **Căn cứ** | `base/AI_Study_Mentor_SDD.md` v0.8 (Mục 1.7, 3.3, 3.5, 3.8, 3.9) · `base/AI_Study_Mentor_User_MVP_Function_List.md` · `05_Cau_Truc_Backend_WebAdmin.md` |
| **Bản v2 (đề xuất)** | **App gọi trực tiếp AI và dịch vụ ngoài → ghi Room → đồng bộ lên server.** Server chỉ còn 2 việc với app: **backup** dữ liệu và **cấp cấu hình** (setting, prompt, giới hạn request). Tóm tắt thay đổi: Mục 0 · việc còn lại ở các tài liệu khác: Mục 15 |
| **API (v3)** | Đồng bộ **App-first**: 4 Api, 5 endpoint; bản ghi định danh bằng `uid`, gửi lại không sai, không mất dữ liệu — phía app: Mục 8 · hợp đồng API: `05`, Mục 5 |
| **Mục tiêu** | Cấu trúc MVVM đơn giản cho người mới: 1 module, ít package, luồng một chiều, mỗi nghiệp vụ là 1 UseCase, mỗi Repository phụ trách 1 nhóm chức năng |
| **Công nghệ** | Kotlin · XML + ViewBinding · Fragment + Navigation · ViewModel + StateFlow · Hilt · Retrofit + kotlinx.serialization · Gemini / OpenAI (REST, gọi trực tiếp) · Supabase Auth + Storage (supabase-kt) · Room + SQLCipher · WorkManager · FCM |
| **IDE** | Android Studio (bản stable mới nhất) · `minSdk 26` |

---

## 0. Thay đổi so với bản trước

| | Trước (v1) | Nay (v2) |
|---|---|---|
| Gọi AI (Gemini / OpenAI) | App → server → AI | **App → AI trực tiếp** (`integration/ai/`) |
| Ảnh / PDF | App → server → Storage | Tệp giữ ở máy, gửi thẳng cho AI; `SyncWorker` upload **Supabase Storage** khi backup |
| Nơi ghi dữ liệu đầu tiên | Server (app giữ bản cache) | **Room** (server giữ bản sao lưu) |
| Nghiệp vụ: quota, prompt, XP, level, kiểm tra trùng | `Services/` của server | **UseCase** của app |
| Điểm bài làm, XP | Server chấm lại, ghi đè kết quả của app | App chấm là kết quả chính thức |
| Cấu hình (setting, prompt, quota, model AI) | Chỉ server đọc `app_settings` | App tải về bảng `app_settings` trong Room |
| Vai trò server với app | Xử lý mọi request | **Backup** (`POST /sync/push`) + **khôi phục** (`GET /sync/pull`) + **cấu hình** (`GET /config`, tải mỗi lần đăng nhập) |
| API tới server *(v3)* | 11 Api (8 Pull · 2 Push · 1 Status) | **4 Api, 5 endpoint**: `ConfigApi`, `SyncApi`, `AccountApi`, `LeaderboardApi` (`data/remote/api/`) |
| Định danh bản ghi *(v3)* | `local_id` + `server_id` do server trả về | `local_id` (khóa trong Room) + **`uid`** (UUID app sinh lúc tạo, dùng chung với server) |
| Chặn ghi trùng, mất cập nhật *(v3)* | `requestId` + bảng `sync_requests` ở server | Gửi **snapshot + `rowVersion`**; Outbox 1 dòng / bản ghi (Mục 6.1, 8) |

**Giữ nguyên:** 7 package gốc · `integration/` · toàn bộ `ui/`, `res/`, điều hướng · luồng MVVM và 7 luật · Supabase Auth, FCM · Outbox + `SyncWorker` (cách làm bên trong đổi ở v3) · `QuizGrader`.

**Thay đổi:** `data/remote/` (nay `api/`, `dto/`, `integration/`) · thêm `data/repository/sync/` (10 handler) · 7 bảng Room mới (Room = 16 bảng server + `outbox`) · Feedback ghi Room trước rồi backup (code mẫu Mục 10) · 2 Repository mới (`IAiRepository`, `IConfigRepository`) · 1 UseCase mới (`GetAiAnswerUseCase`), 1 UseCase đổi tên (`AttachFileUseCase`) · các bước của `SyncWorker`.

---

## 1. Vai trò của App trong hệ thống

```
                          ┌──► Gemini / OpenAI      hỏi đáp, sinh câu hỏi, nhận xét  ┐
Student ──► Android App ──┼──► Supabase Auth        đăng ký, đăng nhập, 2FA          ├─ gọi TRỰC TIẾP
             │  Room      ├──► Supabase Storage     lưu ảnh / PDF                    │
             │ (bản chính)└──◄ FCM                  nhận push                        ┘
             │
             └──HTTPS /api/v1/*──► AIStudyMentor Server ──► PostgreSQL (bản sao lưu, số liệu cho Admin)
                   ▲ GET /config       CẤU HÌNH: setting, prompt, giới hạn request — mỗi lần đăng nhập
                   ▼ POST /sync/push   BACKUP dữ liệu từ Room
                   ▲ GET /sync/pull    KHÔI PHỤC khi đổi máy · thông báo mới · Admin trả lời phản hồi
```

| Quy định | Hệ quả trong App |
|---|---|
| **AI và dịch vụ ngoài gọi trực tiếp từ app** | `integration/ai` (Gemini, lỗi thì OpenAI), `integration/storage`, Supabase Auth, FCM |
| **Ghi Room trước, đồng bộ sau** | Mọi dữ liệu (kể cả kết quả AI) ghi Room ⇒ UI đọc Room ⇒ Outbox ⇒ `SyncWorker` backup lên server |
| **Server chỉ làm 2 việc với app:** backup và cấp cấu hình | `POST /sync/push` (backup) · `GET /sync/pull` (khôi phục) · `GET /config` (setting, prompt, quota — tải khi đăng nhập) — Mục 8 |
| **Nghiệp vụ nằm ở app** | UseCase lo quota, dựng yêu cầu AI, chấm bài, cộng XP, lên cấp, kiểm tra câu hỏi trùng |
| **Offline-first** (SDD 3.5) | Mất mạng vẫn xem lại, tìm kiếm, làm bài, xem tiến độ; chỉ gọi AI và bảng xếp hạng là cần mạng |
| **Chấm bài trên máy** (OD-14) | App chấm bằng `QuizGrader` và cộng XP ngay; đó là kết quả chính thức, server chỉ lưu lại |
| Câu hỏi soạn khi offline (OD-10) | Lưu Room với `requestId`, `requestState = RECEIVED`; có mạng thì `SyncWorker` gọi AI trực tiếp |
| Dữ liệu nhạy cảm (SDD D8) | Room mã hóa bằng **SQLCipher**; session Supabase lưu mã hóa bằng khóa trong **Android Keystore**; khóa AI lấy từ cấu hình server, lưu trong Room, **không** nằm trong mã nguồn |

---

## 2. Kiến trúc MVVM

### 2.1 Luồng một chiều

```
┌─────────────── UI (ui/) ───────────────┐
│ Fragment + XML (ViewBinding)            │  ── người dùng bấm ──►  ViewModel.hàm()
│        ▲ collect uiState / message      │
│ ViewModel (@HiltViewModel)              │  ── gọi ──►  UseCase
└─────────────────────────────────────────┘
                                   │
┌────────────── USECASE (usecase/) ▼──────────────────────────────────────────┐
│ <Động từ><Đối tượng>UseCase: luật nghiệp vụ, phối hợp nhiều Repository      │
└──────────────────────────────────┬──────────────────────────────────────────┘
                                   │ gọi Repository (interface)
┌─────────────── DATA (data/) ─────▼──────────────────────────────────────────┐
│ RepositoryImpl ──► Room Dao      ──► SQLite (SQLCipher)   ◄── GHI TRƯỚC     │
│                ──► integration/  ──► Gemini/OpenAI · Supabase Auth, Storage │
│                ──► Retrofit Api  ──► Server: cấu hình · backup · khôi phục  │
│                ──► SyncScheduler ──► WorkManager (SyncWorker)               │
└─────────────────────────────────────────────────────────────────────────────┘
```

| Thành phần | Trách nhiệm | **Không** làm |
|---|---|---|
| **Fragment** (View) | Hiển thị, nhận thao tác, collect state từ ViewModel, điều hướng | Gọi API/DB, giữ dữ liệu, chứa luật nghiệp vụ |
| **ViewModel** | Giữ UI state (`StateFlow`), kiểm tra dữ liệu nhập, **gọi UseCase**, sống qua xoay màn hình | Tham chiếu View/Context/Fragment, gọi Repository/Api/Dao trực tiếp |
| **UseCase** | **Luật nghiệp vụ** của 1 hành động: kiểm tra điều kiện, tính toán (chấm bài, cộng XP, dựng màn game), phối hợp nhiều Repository. 1 class = 1 nghiệp vụ, 1 hàm `operator fun invoke` | Biết gì về UI/Context, gọi Api/Dao/`integration`/`SyncScheduler` trực tiếp, gọi UseCase khác |
| **Repository** | Nguồn dữ liệu duy nhất cho UseCase: **ghi/đọc Room**, gọi dịch vụ ngoài qua `integration/`, ghi Outbox và hẹn `SyncScheduler` | Biết gì về UI; chứa luật nghiệp vụ |
| **Integration** | Gọi dịch vụ ngoài: AI, Supabase Auth, Storage, FCM | Luật nghiệp vụ, dùng Dao |
| **Api** (Retrofit) | Khai báo endpoint server: cấu hình, backup, khôi phục | Logic |
| **Dao** (Room) | Truy vấn SQLite | Logic |
| **SyncWorker** | Khi có mạng: trả lời câu hỏi chờ, backup Outbox, tải cấu hình, khôi phục | Hiển thị UI |

### 2.2 Bảy luật bắt buộc

| # | Luật | Đúng | Sai |
|---|---|---|---|
| A1 | **Fragment chỉ nói chuyện với ViewModel của nó** | `viewModel.send(...)` | Fragment tiêm `IFeedbackRepository` hoặc `FeedbackDao` |
| A2 | **ViewModel chỉ gọi UseCase — mọi màn hình đều qua UseCase** | `sendFeedbackUseCase(category, content)` | ViewModel tiêm `IFeedbackRepository`, dùng `ConversationDao`, `Retrofit`, `Context` |
| A3 | **Chỉ Repository dùng Api, Dao, `integration/`, SyncScheduler** | `ChatRepositoryImpl`, `AiRepositoryImpl` | ViewModel hoặc UseCase gọi `AiGateway`, `SyncScheduler.enqueue()` |
| A4 | **Ghi Room trước, đồng bộ sau**: kết quả AI và thao tác của user ⇒ ghi Room (+ Outbox) ⇒ UI đọc Room (Flow) ⇒ `SyncWorker` backup. App không chờ server | `ObserveMessagesUseCase` trả `Flow` lấy từ `chatRepository.observeMessages(id)` (Dao) | Chờ server trả 200 rồi mới hiện câu trả lời AI |
| A5 | **Mọi kết quả gọi mạng trả về `AppResult`** (không ném exception lên ViewModel) | `AppResult.Success` / `AppResult.Error` | `try/catch` Retrofit trong ViewModel |
| A6 | **Dịch vụ ngoài chỉ gọi qua `integration/`; khóa AI không nằm trong mã nguồn** (lấy từ cấu hình server, lưu trong Room mã hóa) | `aiRepository.ask(...)` ⇒ `AiGateway` | Ghi cứng khóa AI trong code; ViewModel tự gọi Gemini |
| A7 | **UseCase chỉ gọi Repository (qua interface) và hàm thuần ở `utils/`**; không gọi UseCase khác, không giữ View/Context | `SubmitQuizUseCase` dùng `IGameRepository` + `QuizGrader` | UseCase tiêm `SyncApi`, `ConversationDao`, `Context` hoặc UseCase khác |

### 2.3 Áp dụng SOLID

| Nguyên tắc | Áp dụng | Ví dụ |
|---|---|---|
| **S** — Single Responsibility | Fragment chỉ hiển thị · ViewModel chỉ giữ state · UseCase chỉ giữ luật của 1 nghiệp vụ · Repository chỉ lấy/lưu dữ liệu · `QuizGrader` chỉ chấm điểm · `SyncWorker` chỉ đồng bộ | `QuizPlayFragment` / `QuizPlayViewModel` / `SubmitQuizUseCase` / `IGameRepository` / `QuizGrader` |
| **O** — Open/Closed | Thêm nhóm chức năng = thêm Repository + UseCase + màn hình mới; thêm nhà cung cấp AI = thêm 1 class `IAiProvider`. Không sửa cái cũ | Learning Path sau MVP: `ILearningPathRepository`, `GetLearningPathUseCase`, `ui/learningpath/` · `ClaudeProvider : IAiProvider` |
| **L** — Liskov Substitution | `FakeFeedbackRepository` thay được `FeedbackRepositoryImpl` khi test UseCase và ViewModel | Unit test không cần mạng |
| **I** — Interface Segregation | Mỗi nhóm chức năng 1 Repository; Api chia theo việc (cấu hình, đồng bộ, tài khoản, xếp hạng), không có "ApiService" chứa mọi endpoint; mỗi loại dữ liệu đồng bộ 1 `ISyncHandler` | `ConfigApi`, `SyncApi`, `LeaderboardApi` · `FeedbackSyncHandler` |
| **D** — Dependency Inversion | ViewModel phụ thuộc UseCase; UseCase phụ thuộc **interface** Repository (`I<Nhóm>Repository`); Hilt `@Binds` gắn `Impl` trong `di/RepositoryModule.kt` (UseCase là class thường có `@Inject constructor`, không cần khai báo) | `FeedbackViewModel(sendFeedbackUseCase)` → `SendFeedbackUseCase(feedbackRepository: IFeedbackRepository)` |

### 2.4 Trạng thái màn hình

Mỗi ViewModel có **tối đa 2 luồng** để Fragment theo dõi:

| Luồng | Kiểu | Dùng cho |
|---|---|---|
| `uiState` | `StateFlow<UiState<T>>` (hoặc data class riêng nếu màn hình phức tạp) | Loading / Success / Empty / Error — trạng thái hiện tại của màn hình |
| `message` | `SharedFlow<String>` | Thông báo một lần: Toast/Snackbar ("Đã lưu", "Sẽ gửi khi có mạng") |

```kotlin
// utils/UiState.kt
sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data object Empty : UiState<Nothing>
    data class Error(val message: String) : UiState<Nothing>
}
```

> Mỗi màn hình có đủ trạng thái **loading / empty / error** (Definition of Done — SDD 3.3). Layout dùng chung: `view_state_loading.xml`, `view_state_empty.xml`, `view_state_error.xml`.

---

## 3. Bản đồ chức năng (1 nhóm chức năng = 1 dọc)

| Nhóm chức năng | Gọi trực tiếp (`integration/`) | Api server (Retrofit) | UseCase (`usecase/`) | Repository | Room Dao | Màn hình (`ui/`) |
|---|---|---|---|---|---|---|
| Đăng ký, đăng nhập, 2FA (F01, F02, F42, F43) | Supabase Auth | — | `usecase/auth/` | `IAuthRepository` | — | `auth/` |
| Cấu hình *(mới)* | — | `ConfigApi` (do `ISyncRepository` gọi) | — (UseCase khác đọc) | `IConfigRepository` | `ConfigDao` | — |
| Gọi AI *(mới)* (quota, F45) | `AiGateway` → Gemini / OpenAI | — | — (UseCase chat, game, progress gọi) | `IAiRepository` | `AiUsageDao`, `ConfigDao`, `ProfileDao`, `OutboxDao` | — |
| Hồ sơ (F03–F05) | — | — (tải về / backup qua `ISyncRepository`) | `usecase/profile/` | `IAccountRepository` | `ProfileDao`, `OutboxDao` | `profile/` |
| Hỏi AI + đính kèm (F06–F15, F47) | AI (qua `IAiRepository`) | — | `usecase/chat/` | `IChatRepository` | `ConversationDao`, `OutboxDao` | `chat/` |
| Lịch sử (F16–F20) | — | — | `usecase/history/` | `IHistoryRepository` | `ConversationDao`, `OutboxDao` | `history/` |
| Game / Practice / Exam (F21–F27) | AI (qua `IAiRepository`) | — | `usecase/game/` | `IGameRepository` | `GameDao`, `AttemptDao`, `OutboxDao` | `game/` |
| Đồng bộ (F46, F47) | `StorageClient` (upload tệp) | `SyncApi`, `ConfigApi`, `AccountApi` | `usecase/sync/` | `ISyncRepository` | `OutboxDao`, `ConfigDao` + mọi Dao qua `repository/sync/` | — (`sync/SyncWorker`; kéo làm mới ở các danh sách) |
| Tiến độ (F28–F32) | AI nhận xét (qua `IAiRepository`) | — | `usecase/progress/` | `IProgressRepository` | `ConversationDao`, `AttemptDao` | `progress/` |
| Gamification (F33–F37) | — | `LeaderboardApi` (cần mạng, không lưu Room) | `usecase/gamification/` | `IGamificationRepository` | `GamificationDao`, `ProfileDao`, `ConfigDao`, `OutboxDao` | `gamification/` |
| Thông báo (F38–F41, F60) | FCM (nhận) | — (tải về qua `ISyncRepository`) | `usecase/notification/` | `INotificationRepository` | `NotificationDao`, `OutboxDao` | `notification/` |
| Phản hồi (F59) | — | — (backup và tải trả lời của Admin qua `ISyncRepository`) | `usecase/feedback/` | `IFeedbackRepository` | `FeedbackDao`, `OutboxDao` | `feedback/` |

**`data/remote/` — 3 thư mục** (v3 bỏ `pull/`, `push/`, `status/`):

| Thư mục | Chứa |
|---|---|
| `api/` | 4 Retrofit Api tới server: `ConfigApi` (`GET /config`) · `SyncApi` (`POST /sync/push`, `GET /sync/pull`) · `AccountApi` (`PUT /me/fcm-token`) · `LeaderboardApi` (`GET /leaderboard`) |
| `dto/` | DTO cùng tên với server; `dto/record/` là phần `data` của 10 loại dữ liệu đồng bộ |
| `integration/` | Dịch vụ app gọi trực tiếp: **`ai/`** (Gemini, OpenAI), **`storage/`** (Supabase Storage), Supabase Auth, FCM |

Mọi dữ liệu của user lên / xuống server đều qua **`SyncApi`** và chỉ `ISyncRepository` dùng nó. Thêm chức năng mới không cần thêm Api (trừ khi chỉ đọc online như `LeaderboardApi`).

**Nghiệp vụ chuyển từ server về app:**

| Trước ở server (`05`) | Nay ở app |
|---|---|
| `ChatService`, `GameService`, `HistoryService`, `ProgressService` | UseCase cùng nhóm (Mục 5.2) |
| `AiGatewayService` + `AiPrompts` + `GeminiProvider`, `OpenAiProvider` | `IAiRepository` + `integration/ai/` (Mục 4.1); mẫu prompt lấy từ cấu hình |
| `GamificationService.AddXpAsync` | `IGamificationRepository.addXp()` + `utils/LevelCalculator` |
| `SettingService` | `IConfigRepository` đọc bảng `app_settings` trong Room |
| `UploadService` | `integration/storage/StorageClient` (`SyncWorker` upload khi backup) |
| `SyncService` chấm lại bài làm | Bỏ — `QuizGrader` trên máy là nơi chấm duy nhất |

**Tên DTO giống hệt server** (`GameBundleDto`, `SyncChangeDto`, `AppConfigDto`…) ⇒ đọc tài liệu server là biết DTO bên app.

---

## 4. Cây thư mục

```
AIStudyMentorApp/
├── app/
│   ├── build.gradle.kts                    # plugins, buildConfigField API_BASE_URL, SUPABASE_URL,
│   │                                         SUPABASE_ANON_KEY
│   ├── proguard-rules.pro                  # rule R8 cho Retrofit, kotlinx.serialization, SQLCipher
│   ├── google-services.json                # cấu hình Firebase (KHÔNG commit)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/aistudymentor/
│       │   │   ├── AiStudyMentorApp.kt     # @HiltAndroidApp · WorkManager + HiltWorkerFactory ·
│       │   │   │                             tạo notification channel
│       │   │   ├── MainActivity.kt         # Single Activity: NavHost + BottomNav · splash · điều
│       │   │   │                             hướng khi đăng xuất
│       │   │   ├── MainViewModel.kt        # Kiểm tra session ⇒ vào Login / ProfileSetup / Home
│       │   │   │
│       │   │   ├── data/
│       │   │   │   ├── remote/
│       │   │   │   │   ├── api/            # 1. SERVER — 4 Retrofit Api, 5 endpoint (`05`, Mục 5)
│       │   │   │   │   │   ├── ConfigApi.kt             # GET /config — chỉ ISyncRepository gọi
│       │   │   │   │   │   ├── SyncApi.kt               # POST /sync/push · GET /sync/pull — chỉ
│       │   │   │   │   │   │                              ISyncRepository gọi
│       │   │   │   │   │   ├── AccountApi.kt            # PUT /me/fcm-token — chỉ ISyncRepository gọi
│       │   │   │   │   │   └── LeaderboardApi.kt        # GET /leaderboard — IGamificationRepository
│       │   │   │   │   │                                  (online, không lưu Room)
│       │   │   │   │   ├── dto/            # @Serializable — cùng tên với DTOs/ của server
│       │   │   │   │   │   ├── common/        ApiResponse.kt
│       │   │   │   │   │   ├── config/        AppConfigDto.kt · LevelRewardDto.kt
│       │   │   │   │   │   ├── sync/          SyncPushRequestDto.kt · SyncChangeDto.kt · SyncPushResultDto.kt
│       │   │   │   │   │   │                  SyncChangeResultDto.kt · SyncPullResponseDto.kt · SyncItemDto.kt
│       │   │   │   │   │   ├── record/        `data` của 10 loại đồng bộ: ProfileDto · ConversationDto
│       │   │   │   │   │   │                  MessageDto · GameBundleDto (QuizDto, QuestionDto) · AttemptDto
│       │   │   │   │   │   │                  (AnswerDto) · XpEntryDto · AiUsageLogDto · UserRewardDto
│       │   │   │   │   │   │                  NotificationDto · FeedbackDto
│       │   │   │   │   │   ├── account/       UpdateFcmTokenRequestDto.kt
│       │   │   │   │   │   ├── history/       HistoryItemDto.kt · SubjectCountDto.kt (nay do Room
│       │   │   │   │   │   │                  tính — giữ lớp để UI không đổi)
│       │   │   │   │   │   ├── game/          CreateGameRequestDto.kt (đầu vào của UseCase)
│       │   │   │   │   │   ├── progress/      ProgressSummaryDto.kt · InsightDto.kt (nay do Room +
│       │   │   │   │   │   │                  AI tính — giữ lớp để UI không đổi)
│       │   │   │   │   │   └── gamification/  XpStatusDto.kt · LeaderboardDto.kt
│       │   │   │   │   └── integration/    # 2. TÍCH HỢP — dịch vụ ngoài, app GỌI TRỰC TIẾP
│       │   │   │   │       ├── AuthInterceptor.kt       # gắn "Authorization: Bearer <token>" khi
│       │   │   │   │       │                              gọi server
│       │   │   │   │       ├── SecureSessionManager.kt  # lưu session Supabase bằng SecureStorage
│       │   │   │   │       │                              (mã hóa)
│       │   │   │   │       ├── ai/                      # MỚI — gọi Gemini / OpenAI (Mục 4.1)
│       │   │   │   │       │   ├── IAiProvider.kt · GeminiProvider.kt · OpenAiProvider.kt
│       │   │   │   │       │   ├── AiGateway.kt         # Gemini; lỗi / timeout / sai JSON ⇒ OpenAI
│       │   │   │   │       │   ├── AiPrompts.kt         # ghép mẫu prompt (từ cấu hình) với dữ liệu
│       │   │   │   │       │   └── AiDtos.kt            # AiRequestDto · AiResultDto · AiAnswerDto
│       │   │   │   │       │                              AiQuestionDto
│       │   │   │   │       ├── storage/StorageClient.kt # MỚI — upload ảnh/PDF lên Supabase Storage
│       │   │   │   │       └── fcm/AppFirebaseMessagingService.kt   # onNewToken ⇒ lưu chờ + đồng
│       │   │   │   │                                                  bộ · onMessageReceived ⇒ hiển
│       │   │   │   │                                                  thị + hẹn đồng bộ (pull)
│       │   │   │   │
│       │   │   │   ├── local/
│       │   │   │   │   ├── AppDatabase.kt  # @Database: 17 entity, 10 dao · mở bằng SQLCipher
│       │   │   │   │   ├── Converters.kt   # List<String> ⇄ JSON (accepted_answers, subjects)
│       │   │   │   │   ├── entity/         # Dữ liệu CỦA CHÍNH USER — Room là bản chính (Mục 6)
│       │   │   │   │   │   ├── ProfileEntity.kt
│       │   │   │   │   │   ├── ConversationEntity.kt · MessageEntity.kt
│       │   │   │   │   │   │   ConversationSummaryEntity.kt (MỚI)
│       │   │   │   │   │   ├── GameEntity.kt · QuizEntity.kt · QuestionEntity.kt
│       │   │   │   │   │   ├── QuizAttemptEntity.kt · QuizAnswerEntity.kt
│       │   │   │   │   │   ├── XpLedgerEntity.kt · LevelRewardEntity.kt
│       │   │   │   │   │   │   UserLevelRewardEntity.kt (MỚI)
│       │   │   │   │   │   ├── AiUsageLogEntity.kt · AppSettingEntity.kt (MỚI)
│       │   │   │   │   │   ├── NotificationEntity.kt · FeedbackEntity.kt (MỚI)
│       │   │   │   │   │   └── OutboxEntity.kt          # hàng đợi bản ghi chờ backup — 1 dòng / bản
│       │   │   │   │   │                                  ghi (Mục 6.1)
│       │   │   │   │   └── dao/
│       │   │   │   │       ├── ProfileDao.kt · ConversationDao.kt · GameDao.kt · AttemptDao.kt
│       │   │   │   │       │   NotificationDao.kt · OutboxDao.kt
│       │   │   │   │       └── GamificationDao.kt · AiUsageDao.kt · ConfigDao.kt · FeedbackDao.kt (MỚI)
│       │   │   │   │
│       │   │   │   └── repository/         # I<Nhóm>Repository + <Nhóm>RepositoryImpl — 1 cặp / 1
│       │   │   │                             nhóm chức năng (Mục 5)
│       │   │   │       ├── IAuthRepository.kt · AuthRepositoryImpl.kt
│       │   │   │       ├── IConfigRepository.kt · ConfigRepositoryImpl.kt          (MỚI)
│       │   │   │       ├── IAiRepository.kt · AiRepositoryImpl.kt                  (MỚI)
│       │   │   │       ├── IAccountRepository.kt · AccountRepositoryImpl.kt
│       │   │   │       ├── IChatRepository.kt · ChatRepositoryImpl.kt
│       │   │   │       ├── IHistoryRepository.kt · HistoryRepositoryImpl.kt
│       │   │   │       ├── IGameRepository.kt · GameRepositoryImpl.kt
│       │   │   │       ├── ISyncRepository.kt · SyncRepositoryImpl.kt
│       │   │   │       ├── IProgressRepository.kt · ProgressRepositoryImpl.kt
│       │   │   │       ├── IGamificationRepository.kt · GamificationRepositoryImpl.kt
│       │   │   │       ├── INotificationRepository.kt · NotificationRepositoryImpl.kt
│       │   │   │       ├── IFeedbackRepository.kt · FeedbackRepositoryImpl.kt
│       │   │   │       └── sync/                    # chỉ SyncRepositoryImpl dùng — 1 handler / 1 loại
│       │   │   │           │                          dữ liệu đồng bộ (Mục 8.4)
│       │   │   │           ├── ISyncHandler.kt      # entity · loadChange(uid) · applyPulled(item)
│       │   │   │           └── ProfileSyncHandler · ConversationSyncHandler · MessageSyncHandler
│       │   │   │               GameSyncHandler · AttemptSyncHandler · XpSyncHandler · AiUsageSyncHandler
│       │   │   │               UserRewardSyncHandler · NotificationSyncHandler · FeedbackSyncHandler
│       │   │   │
│       │   │   ├── usecase/                # Nghiệp vụ: 1 class = 1 UseCase, gọi Repository (Mục
│       │   │   │                             5.2) — KHÔNG cần khai báo Hilt
│       │   │   │   ├── auth/          LoginUseCase · RegisterUseCase · LogoutUseCase
│       │   │   │   │                  ResetPasswordUseCase · VerifyMfaUseCase · ToggleMfaUseCase
│       │   │   │   │                  ObserveSessionUseCase
│       │   │   │   ├── profile/       GetProfileUseCase · SaveProfileUseCase
│       │   │   │   ├── home/          GetHomeSummaryUseCase
│       │   │   │   ├── chat/          CheckDuplicateQuestionUseCase · AttachFileUseCase
│       │   │   │   │                  AskQuestionUseCase · GetAiAnswerUseCase (MỚI)
│       │   │   │   │                  ImproveAnswerUseCase · ObserveMessagesUseCase
│       │   │   │   ├── history/       SearchHistoryUseCase · GetBookmarksUseCase
│       │   │   │   │                  ToggleBookmarkUseCase · ReviewConversationUseCase
│       │   │   │   ├── game/          GetGameLibraryUseCase · CreateGameUseCase
│       │   │   │   │                  CreatePracticeFromChatUseCase · GetGameStagesUseCase
│       │   │   │   │                  GetQuizUseCase · StartQuizUseCase · AnswerQuestionUseCase
│       │   │   │   │                  SubmitQuizUseCase · ObserveAttemptUseCase
│       │   │   │   ├── progress/      GetProgressSummaryUseCase · GetInsightsUseCase
│       │   │   │   ├── gamification/  GetXpStatusUseCase · GetRewardsUseCase · ClaimRewardUseCase
│       │   │   │   │                  GetLeaderboardUseCase
│       │   │   │   ├── notification/  ObserveNotificationsUseCase · RefreshNotificationsUseCase
│       │   │   │   │                  MarkNotificationReadUseCase
│       │   │   │   ├── sync/          SyncAllUseCase · GetSyncStatusUseCase
│       │   │   │   └── feedback/      SendFeedbackUseCase · GetMyFeedbackUseCase
│       │   │   │
│       │   │   ├── sync/
│       │   │   │   ├── SyncWorker.kt       # @HiltWorker — tải cấu hình, trả lời câu hỏi chờ, backup
│       │   │   │   │                         Outbox, khôi phục (Mục 8)
│       │   │   │   └── SyncScheduler.kt    # enqueueUniqueWork("sync") với điều kiện có mạng
│       │   │   │
│       │   │   ├── notification/
│       │   │   │   └── NotificationHelper.kt            # tạo channel (F38–F41, admin) + hiện thông
│       │   │   │                                          báo, mở đúng màn hình
│       │   │   │
│       │   │   ├── di/
│       │   │   │   ├── AppModule.kt        # Json, Supabase (Auth + Storage), OkHttp cho server +
│       │   │   │   │                         OkHttp riêng cho AI, Retrofit, 4 Api, AppDatabase, 10 Dao
│       │   │   │   └── RepositoryModule.kt # @Binds interface ⇄ Impl (12 dòng) + @Binds @IntoSet
│       │   │   │                             10 ISyncHandler
│       │   │   │
│       │   │   ├── utils/                  # Dùng chung, KHÔNG chứa màn hình
│       │   │   │   ├── AppConstants.kt     # Hằng số: GameMode, QuestionType, SyncState,
│       │   │   │   │                         SyncEntity, PushStatus, Xp, giá trị mặc định của cấu hình...
│       │   │   │   ├── AppResult.kt        # Success / Error(code, message)
│       │   │   │   ├── SafeApiCall.kt      # Gọi Retrofit ⇒ AppResult, đọc errorCode từ ApiResponse
│       │   │   │   ├── AppJson.kt          # cấu hình kotlinx Json dùng chung
│       │   │   │   ├── UiState.kt
│       │   │   │   ├── SecureStorage.kt    # Mã hóa AES-GCM bằng khóa Android Keystore
│       │   │   │   ├── NetworkMonitor.kt   # Flow<Boolean> có mạng hay không (banner offline)
│       │   │   │   ├── QuizGrader.kt       # Chấm câu trả lời trên máy (F27)
│       │   │   │   ├── LevelCalculator.kt  # total_xp ⇒ level theo xp.level_thresholds (F34)
│       │   │   │   ├── PasswordValidator.kt # Độ mạnh mật khẩu (F42)
│       │   │   │   ├── DateUtils.kt        # ISO 8601 UTC ⇄ hiển thị giờ Việt Nam
│       │   │   │   └── Extensions.kt       # collectWhenStarted, showToast, View.isVisible...
│       │   │   │
│       │   │   └── ui/                     # Mỗi màn hình = 1 Fragment + 1 ViewModel (Mục 7)
│       │   │       ├── auth/          LoginFragment · LoginViewModel · RegisterFragment
│       │   │       │                  RegisterViewModel · ForgotPasswordFragment
│       │   │       │                  ForgotPasswordViewModel · MfaVerifyFragment
│       │   │       │                  MfaVerifyViewModel
│       │   │       ├── profile/       ProfileSetupFragment · ProfileSetupViewModel
│       │   │       │                  ProfileFragment · ProfileViewModel
│       │   │       ├── home/          HomeFragment · HomeViewModel
│       │   │       ├── chat/          ChatFragment · ChatViewModel · MessageAdapter
│       │   │       │                  DuplicateQuestionDialog · PracticeSetupDialog
│       │   │       ├── history/       HistoryFragment · HistoryViewModel · HistoryAdapter
│       │   │       │                  BookmarkFragment · BookmarkViewModel
│       │   │       ├── game/          GameListFragment · GameListViewModel · GameAdapter
│       │   │       │                  CreateGameDialog · StageListFragment · StageListViewModel
│       │   │       │                  QuizPlayFragment · QuizPlayViewModel · QuizResultFragment
│       │   │       │                  QuizResultViewModel
│       │   │       ├── progress/      ProgressFragment · ProgressViewModel
│       │   │       ├── gamification/  RewardFragment · RewardViewModel · LeaderboardFragment
│       │   │       │                  LeaderboardViewModel
│       │   │       ├── notification/  NotificationFragment · NotificationViewModel
│       │   │       │                  NotificationAdapter
│       │   │       └── feedback/      FeedbackFragment · FeedbackViewModel
│       │   │
│       │   └── res/
│       │       ├── layout/             # activity_main · fragment_* · item_* · dialog_* ·
│       │       │                         view_state_*
│       │       ├── navigation/nav_main.xml       # 1 graph cho cả app
│       │       ├── menu/bottom_nav_menu.xml      # Home · Lịch sử · Game · Tiến độ · Hồ sơ
│       │       ├── values/             # strings.xml · colors.xml · themes.xml (Material 3) ·
│       │       │                         dimens.xml
│       │       ├── values-night/       # theme tối
│       │       ├── drawable/ · mipmap-*/
│       │       └── xml/
│       │           ├── network_security_config.xml   # chỉ HTTPS
│       │           ├── data_extraction_rules.xml     # không sao lưu DB, session
│       │           └── file_paths.xml                # FileProvider cho ảnh chụp camera
│       │
│       ├── debug/res/xml/network_security_config.xml # chỉ bản debug: cho phép http://10.0.2.2
│       │                                               (backend chạy local)
│       └── test/java/com/aistudymentor/   # QuizGraderTest · PasswordValidatorTest ·
│                                            SubmitQuizUseCaseTest · FeedbackViewModelTest
│
├── gradle/libs.versions.toml               # phiên bản mọi thư viện (Mục 13)
├── build.gradle.kts · settings.gradle.kts · gradle.properties
└── local.properties                        # sdk.dir · API_BASE_URL · SUPABASE_URL ·
                                              SUPABASE_ANON_KEY · khóa AI cho bản debug (KHÔNG
                                              commit)
```

**Tổng:** 7 package chính — `data` (remote, local, repository), `usecase`, `sync`, `notification`, `di`, `utils`, `ui`.

### 4.1 Gọi AI trực tiếp — `integration/ai/` + `IAiRepository`

Thay cho `AiGatewayService` của server. Mọi lệnh gọi AI trong app đi qua **một cổng**: `IAiRepository`.

```
UseCase ─► IAiRepository.ask() · extractText() · improve() · generateQuestions() · insight()
             1. Chặn nội dung không phù hợp (F45)       ─ `abuse.blocked_keywords`   ⇒ VALIDATION_ERROR
             2. Kiểm quota: đếm `ai_usage_logs` hôm nay  ─ so với `quota.*`           ⇒ QUOTA_EXCEEDED
             3. AiPrompts: mẫu `prompt.*` + hồ sơ (cấp học, phong cách giải thích) + ngữ cảnh
             4. AiGateway ─► Gemini ─ lỗi / timeout / sai JSON ⇒ OpenAI ─ vẫn lỗi     ⇒ AI_UNAVAILABLE
             5. Ghi `ai_usage_logs` (feature, provider, model, token, status) + Outbox `ai_usage`
          ◄─ AppResult<…>      (bước 1, 2, 3, 5 chỉ đọc/ghi Room; riêng bước 4 ra mạng)
```

| `feature` | Hàm `IAiRepository` | UseCase gọi | Kết quả |
|---|---|---|---|
| `chat` | `ask(câu hỏi, tệp?, summary)` | `GetAiAnswerUseCase` | `AiAnswerDto` (`answer`, `steps`, `keyConcepts`, `commonMistakes`, `followUps`, `subject`) |
| `image_extract` | `extractText(tệp)` | `CheckDuplicateQuestionUseCase` | Đề bài dạng chữ (để so trùng) |
| `enhance` | `improve(câu trả lời, yêu cầu)` | `ImproveAnswerUseCase` | Câu trả lời mới |
| `game` · `practice` | `generateQuestions(chủ đề, loại câu hỏi, độ khó, số câu)` | `CreateGameUseCase`, `CreatePracticeFromChatUseCase` | `List<AiQuestionDto>` (kèm đáp án, giải thích) |
| `insight` | `insight(số liệu tiến độ)` | `GetInsightsUseCase` | `InsightDto` |

| # | Quy tắc |
|---|---|
| G1 | Chỉ `AiRepositoryImpl` dùng `AiGateway`; ViewModel, UseCase và Repository khác **không** gọi provider trực tiếp |
| G2 | `integration/ai` dùng `OkHttpClient` **riêng**, không gắn `AuthInterceptor` ⇒ không gửi token Supabase cho Google / OpenAI |
| G3 | AI phải trả JSON đúng cấu trúc (`AiAnswerDto`, `AiQuestionDto`); sai cấu trúc ⇒ coi là lỗi, thử nhà cung cấp kế tiếp |
| G4 | Khóa AI, model, prompt, quota đọc từ `app_settings` **mỗi lần gọi** ⇒ Admin đổi trên Web Admin, app áp dụng từ lần đồng bộ kế, không cần phát hành lại |
| G5 | Chưa tải được cấu hình ⇒ dùng `AppConstants.Defaults` và prompt mặc định trong `AiPrompts`; riêng bản **debug** được đọc khóa AI từ `local.properties` để chạy khi chưa có server |
| G6 | Ảnh / PDF gửi thẳng cho AI từ tệp trong máy, không cần upload trước |
| G7 | Offline không gọi AI: câu hỏi giữ `RECEIVED`, `SyncWorker` gọi `GetAiAnswerUseCase` khi có mạng |

**Đánh đổi cần biết** (so với bản gọi qua server):

- **Khóa AI nằm trên thiết bị** (dù đã mã hóa) vẫn có thể bị lấy ra ⇒ dùng khóa có hạn mức chi tiêu; Admin đổi khóa qua cấu hình khi cần.
- **Quota và XP do app tính** ⇒ người dùng cố ý can thiệp được; server vẫn nhận `ai_usage_logs`, `xp_ledger` để Admin theo dõi và khóa tài khoản.

### 4.2 Mỗi package chứa gì — được / không được dùng gì

| Package | Chứa | Được dùng | **Không** được dùng |
|---|---|---|---|
| `ui/<nhóm>` | Fragment, ViewModel, Adapter, Dialog | `usecase` (chỉ ViewModel), entity/DTO để hiển thị, `utils` | Repository, Api, Dao, `integration`, `SyncScheduler` |
| `usecase/<nhóm>` | UseCase (class, không có interface) | `data/repository` (interface), hàm thuần ở `utils` (`QuizGrader`, `LevelCalculator`, `PasswordValidator`) | Api, Dao, `integration`, `SyncScheduler`, Context/View, UseCase khác |
| `data/repository` | Interface + Impl; `sync/` chứa 10 `ISyncHandler` (chỉ `SyncRepositoryImpl` dùng) | Api, Dao, `integration` (`AiGateway`, `StorageClient`, Supabase Auth), `SyncScheduler`, `utils` | Fragment, ViewModel, UseCase, View |
| `data/remote` | 3 thư mục: `api/` (4 Retrofit Api tới server), `dto/`, `integration/` (AI, Supabase Auth, Storage, FCM) | kotlinx.serialization, OkHttp, supabase-kt; riêng `integration/fcm`: `SecureStorage`, `SyncScheduler`, `NotificationHelper` | Dao, Repository |
| `data/local` | Room Database, Entity, Dao | Room | Api, Repository |
| `sync` | `SyncWorker`, `SyncScheduler` | `ISyncRepository`, `GetAiAnswerUseCase` (trả lời câu hỏi chờ) | Fragment, ViewModel |
| `notification` | Hiển thị thông báo (`NotificationHelper`: channel, deep link) | Android `NotificationCompat` | Repository nghiệp vụ |
| `di` | Hilt module | Tất cả (chỉ để khởi tạo) | Logic |
| `utils` | Hàm/lớp dùng chung | Thư viện Android/Kotlin | Repository, màn hình |

---

## 5. Repository và UseCase

### 5.1 Repository — 12 nhóm chức năng

| Repository | Trách nhiệm | Chức năng | Dùng |
|---|---|---|---|
| `IAuthRepository` | Đăng ký, đăng nhập, đăng xuất, quên mật khẩu, 2FA TOTP qua Supabase · theo dõi trạng thái phiên · `authUid()` (id Supabase của phiên). **Không** tự xóa Room — việc đó do `ISyncRepository` làm theo Mục 8.3 | F01, F02, F43 | `SupabaseClient` |
| `IConfigRepository` *(mới)* | Đọc cấu hình từ bảng `app_settings`: quota, số câu tối đa, mốc level, XP mỗi màn… (`getInt`, `getString`); chưa có thì trả mặc định. **Chỉ đọc** — việc tải về do `ISyncRepository` làm | Phía app của ADM03.03, ADM03.05 | `ConfigDao` |
| `IAiRepository` *(mới)* | **Cổng duy nhất gọi AI** (Mục 4.1): chặn nội dung xấu ⇒ quota ⇒ prompt ⇒ Gemini (lỗi ⇒ OpenAI) ⇒ ghi `ai_usage_logs` + Outbox | F06–F14, F21–F26, F32, F45 | `AiGateway`, `AiUsageDao`, `ConfigDao`, `ProfileDao`, `OutboxDao` |
| `IAccountRepository` | Hồ sơ trong Room (cấp học, môn, phong cách giải thích): sửa ⇒ ghi Room (`row_version + 1`) + Outbox `profile`. Hồ sơ có sẵn trên máy nhờ bước tải về lúc đăng nhập (`ISyncRepository.loadAfterLogin()`) | F03–F05 | `ProfileDao`, `OutboxDao`, `SyncScheduler` |
| `IChatRepository` | Tạo hội thoại · lưu tệp đính kèm vào bộ nhớ app · lưu câu hỏi (`RECEIVED`) · lưu câu trả lời AI + summary + môn học + Outbox `message`, `conversation` (1 transaction) · tìm câu hỏi trùng trong `conversation_summary` · `observeMessages()` từ Room | F06–F15, F47 | `ConversationDao`, `OutboxDao`, `SyncScheduler` |
| `IHistoryRepository` | Danh sách / tìm kiếm / lọc môn / chủ đề thường gặp — **đọc từ Room** · bookmark (Room + Outbox `message`) | F16–F20 | `ConversationDao`, `OutboxDao`, `SyncScheduler` |
| `IGameRepository` | Lưu trọn gói game do AI sinh + Outbox `game` (1 transaction) · đọc thư viện game, câu hỏi từ Room · bắt đầu làm (`IN_PROGRESS`) · lưu từng câu trả lời · **nộp bài**: attempt sang `DONE` + Outbox `attempt` (1 transaction) rồi hẹn đồng bộ | F21–F27 | `GameDao`, `AttemptDao`, `OutboxDao`, `SyncScheduler` |
| `ISyncRepository` | **Nơi duy nhất nói chuyện với server về dữ liệu** (Mục 8): `prepareForUser(authUid)` (đổi user ⇒ xóa dữ liệu cũ) · `loadAfterLogin()` (`GET /config` bản đủ + pull `profile`) · `refreshConfig()` · `pushOutbox()` (upload tệp ⇒ `POST /sync/push`) · `pullAll()` (`GET /sync/pull` từng loại theo con trỏ) · `sendPendingFcmToken()` · `pendingCount()` · `requestSync()`. Chuyển Entity ⇄ DTO qua `repository/sync/` | F46, F47 | `SyncApi`, `ConfigApi`, `AccountApi`, `StorageClient`, 10 `ISyncHandler`, `OutboxDao`, `ConfigDao`, `AppDatabase`, `SecureStorage`, `SyncScheduler` |
| `IProgressRepository` | Tổng câu hỏi, môn dùng nhiều, độ chính xác (D5), thời gian ôn (D11) — **tính từ Room**, xem được offline | F28–F31 | `ConversationDao`, `AttemptDao` |
| `IGamificationRepository` | `addXp()`: ghi `xp_ledger`, cập nhật `total_xp` / `level` / streak, mở reward, ghi Outbox (1 transaction) · `hasXpToday()` · danh sách reward · nhận reward (Room + Outbox `user_reward`) · bảng xếp hạng tuần (`LeaderboardApi`, cần mạng, không lưu Room) | F33–F37 | `GamificationDao`, `ProfileDao`, `ConfigDao`, `OutboxDao`, `LeaderboardApi`, `SyncScheduler` |
| `INotificationRepository` | Hộp thư từ Room · đánh dấu đã đọc (Room + Outbox `notification`) · đếm chưa đọc. Thông báo mới về Room qua `ISyncRepository` (pull) | F38–F41 (nhận), F60 | `NotificationDao`, `OutboxDao`, `SyncScheduler` |
| `IFeedbackRepository` | Gửi phản hồi: ghi Room + Outbox `feedback` (1 transaction), viết được khi offline · `observeMine()` từ Room, kèm trạng thái và ghi chú của Admin | F59 | `FeedbackDao`, `OutboxDao`, `SyncScheduler` |

> **UseCase** được dùng nhiều Repository nếu nghiệp vụ cần (ví dụ `CreatePracticeFromChatUseCase` dùng `IChatRepository` + `IGameRepository`). Repository **không** gọi Repository khác — việc phối hợp nhiều Repository thuộc về UseCase. ViewModel được dùng nhiều UseCase.

### 5.2 UseCase — nghiệp vụ của từng màn hình

**Phân vai:** UseCase quyết định **làm gì** (luật nghiệp vụ — phần trước đây nằm ở `Services/` của server); Repository quyết định **lấy/lưu ở đâu** (Room, dịch vụ ngoài, Outbox).

| Quy tắc | Nội dung |
|---|---|
| Một class = một nghiệp vụ | Tên `<Động từ><Đối tượng>UseCase`, 1 hàm `operator fun invoke(...)`; đặt trong `usecase/<nhóm>/` |
| **Mọi màn hình đều qua UseCase** | Kể cả màn chỉ gọi Repository 1 dòng (`SendFeedbackUseCase`) — để ViewModel không bao giờ biết Repository; sau này thêm luật chỉ sửa UseCase |
| Không có interface | UseCase là class cụ thể (khác Repository). Khi test ViewModel: tạo UseCase thật với `Fake...Repository` |
| Phụ thuộc | Chỉ Repository (interface) và hàm thuần ở `utils/` (`QuizGrader`, `PasswordValidator`). Không Api/Dao/Context, không UseCase khác |
| Kiểu trả về | Hàm `suspend` ⇒ `AppResult<T>` · đọc dữ liệu từ Room ⇒ `Flow<T>` |
| Hilt | `class XxxUseCase @Inject constructor(...)` — không cần khai báo thêm ở `di/` |

| Nhóm | UseCase | Luật nghiệp vụ nằm trong UseCase | Repository dùng |
|---|---|---|---|
| `auth/` | `LoginUseCase` | Đăng nhập; bật 2FA ⇒ trả `MfaRequired`; xong thì `prepareForUser()` (máy còn dữ liệu chưa backup của tài khoản khác ⇒ trả `OtherUserPending(n)` để hỏi lại) ⇒ `loadAfterLogin()`; 403 (bị khóa) ⇒ đăng xuất + báo "Tài khoản đã bị khóa" (Mục 8.3) | `IAuthRepository`, `ISyncRepository` |
| | `RegisterUseCase` | Kiểm tra độ mạnh mật khẩu bằng `PasswordValidator` (F42) rồi mới đăng ký | `IAuthRepository` |
| | `LogoutUseCase` | Còn mục chưa backup ⇒ đồng bộ ngay; vẫn còn ⇒ trả `PendingData(n)` để ViewModel hỏi lại; người dùng đồng ý (`force = true`) mới đăng xuất + xóa Room (Mục 8.3) | `IAuthRepository`, `ISyncRepository` |
| | `ResetPasswordUseCase` · `VerifyMfaUseCase` · `ToggleMfaUseCase` · `ObserveSessionUseCase` | Gọi Repository tương ứng; `ObserveSessionUseCase` trả `Flow` trạng thái phiên cho `MainViewModel` | `IAuthRepository` |
| `profile/` | `GetProfileUseCase` · `SaveProfileUseCase` | `GetProfileUseCase` trả `Flow` từ Room; `SaveProfileUseCase` kiểm tra đã chọn cấp học rồi lưu Room (backup sau) | `IAccountRepository` |
| `home/` | `GetHomeSummaryUseCase` | Gộp XP/level/streak với chủ đề nên ôn cho màn Home | `IGamificationRepository`, `IHistoryRepository` |
| `chat/` | `CheckDuplicateQuestionUseCase` | Chỉ áp dụng cho câu đầu của hội thoại mới; chuẩn hóa chữ rồi so với đề bài gốc trong `conversation_summary` (**chạy được offline**); ảnh/PDF ⇒ nhờ AI đọc chữ trước, mất mạng thì bỏ qua | `IChatRepository`, `IAiRepository` |
| | `AttachFileUseCase` *(tên cũ: `UploadAttachmentUseCase`)* | Kiểm tra JPG/PNG/PDF < 5 MiB (`AppConstants.Upload`) rồi lưu tệp vào bộ nhớ app | `IChatRepository` |
| | `AskQuestionUseCase` | Kiểm tra nội dung không rỗng rồi lưu câu hỏi `RECEIVED` vào Room, trả `messageLocalId` | `IChatRepository` |
| | `GetAiAnswerUseCase` *(mới)* | Trả lời 1 câu hỏi `RECEIVED`: gọi AI ⇒ lưu câu trả lời ⇒ **+5 XP**. Mất mạng ⇒ giữ `RECEIVED` và hẹn đồng bộ. Dùng bởi `ChatViewModel` và `SyncWorker` | `IChatRepository`, `IAiRepository`, `IGamificationRepository` |
| | `ImproveAnswerUseCase` · `ObserveMessagesUseCase` | Gọi AI cải thiện rồi lưu câu trả lời mới · trả `Flow` tin nhắn từ Room | `IChatRepository`, `IAiRepository` |
| `history/` | `SearchHistoryUseCase` · `GetBookmarksUseCase` · `ToggleBookmarkUseCase` · `ReviewConversationUseCase` | Tìm kiếm/lọc môn từ Room · đánh dấu · ôn tập: **+2 XP** nếu hôm nay chưa nhận cho hội thoại đó | `IHistoryRepository`, `IGamificationRepository` |
| `game/` | `GetGameLibraryUseCase` · `GetGameStagesUseCase` · `GetQuizUseCase` | Đọc game, màn, câu hỏi từ Room | `IGameRepository` |
| | `CreateGameUseCase` | Kiểm tra topic bắt buộc, số câu ≤ `game.max_questions` ⇒ dựng màn (STANDARD 3 màn × 10 câu · EXAM 1 màn có giờ; điểm 10/20/30; `xp_reward` theo cấu hình) ⇒ gọi AI sinh câu hỏi từng màn ⇒ lưu trọn gói | `IGameRepository`, `IAiRepository`, `IConfigRepository` |
| | `CreatePracticeFromChatUseCase` | Lấy hội thoại làm nguồn rồi tạo Practice (1 màn, N câu, không giờ) | `IChatRepository`, `IGameRepository`, `IAiRepository`, `IConfigRepository` |
| | `StartQuizUseCase` | Tạo lượt làm `IN_PROGRESS` (sinh `uid`); quiz đang có lượt dở thì làm tiếp | `IGameRepository` |
| | `AnswerQuestionUseCase` | Chấm 1 câu bằng `QuizGrader` ⇒ đúng/sai + giải thích ngay (F27), rồi lưu câu trả lời | `IGameRepository` |
| | `SubmitQuizUseCase` | Tính tổng điểm từ các câu đã chấm rồi nộp; **cộng XP**: lượt đầu ⇒ `xp_reward` của màn (Practice: 5 × số câu đúng); làm lại ⇒ 2 XP, tối đa 1 lần/quiz/ngày | `IGameRepository`, `IGamificationRepository` |
| | `ObserveAttemptUseCase` | Trả `Flow` kết quả + trạng thái backup cho màn kết quả | `IGameRepository` |
| `progress/` | `GetProgressSummaryUseCase` · `GetInsightsUseCase` | Số liệu tính từ Room (xem được offline) · gửi số liệu cho AI để lấy nhận xét (cần mạng) | `IProgressRepository`, `IAiRepository` |
| `gamification/` | `GetXpStatusUseCase` · `GetRewardsUseCase` · `ClaimRewardUseCase` · `GetLeaderboardUseCase` | XP/level, reward, nhận thưởng (Room, backup sau), bảng xếp hạng tuần (cần mạng) | `IGamificationRepository` |
| `notification/` | `ObserveNotificationsUseCase` · `RefreshNotificationsUseCase` · `MarkNotificationReadUseCase` | Hộp thư từ Room · tải mới = hẹn đồng bộ (`requestSync()`) · đánh dấu đã đọc | `INotificationRepository`, `ISyncRepository` |
| `sync/` | `SyncAllUseCase` · `GetSyncStatusUseCase` | Kéo làm mới / "Đồng bộ ngay": hẹn đồng bộ (Mục 8.2) · trả `Flow` số mục đang chờ, số mục lỗi và "đã đồng bộ lúc …" từ Room | `ISyncRepository` |
| `feedback/` | `SendFeedbackUseCase` · `GetMyFeedbackUseCase` | Cắt khoảng trắng nội dung rồi lưu Room (backup sau) · trả `Flow` phản hồi của tôi | `IFeedbackRepository` |

---

## 6. Dữ liệu cục bộ (Room)

### 6.1 Entity — chỉ lưu dữ liệu của chính user

Tên bảng và tên cột **khớp ERD** (`ERD_UML/01_erd.puml`); chỉ khác ở khóa cục bộ, trạng thái đồng bộ và các cột app không cần. Room là **bản chính** của dữ liệu user, server giữ bản sao lưu. (`07_De_Xuat_Bang_Room_Android.md` sẽ cập nhật theo mục này.)

**Quy ước thiết kế**

| # | Nguyên tắc | Hệ quả |
|---|---|---|
| R1 | Room chỉ chứa dữ liệu **của chính user đang đăng nhập** (SDD 3.5) | Không có cột `user_id` ở các bảng con; đổi user, hoặc đăng xuất đã được người dùng xác nhận ⇒ `clearAllTables()` (Mục 8.3) |
| R2 | **Tên bảng = tên bảng server** (`messages`, `quizzes`…); **tên cột = tên cột ERD** (`snake_case`, dùng `@ColumnInfo(name = "…")`) | Đọc ERD là biết Room; dễ viết mapper DTO ⇄ Entity |
| R3 | Bảng **server tạo** dùng khóa của server làm khóa chính | `users` (`user_uid` = id Supabase Auth), `notifications` (`uid` do server sinh), `level_rewards` (`reward_id`), `app_settings` (`setting_key`) |
| R4 | Bảng **app tự tạo** dùng `local_id` tự tăng (khóa ngoại trong Room) + **`uid`** (UUID sinh ngay lúc tạo, `UNIQUE`) — định danh dùng chung với server, **không bao giờ đổi** | `conversations`, `messages`, `games`, `quizzes`, `questions`, `quiz_attempts`, `xp_ledger`, `user_level_rewards`, `ai_usage_logs`, `feedback`. Riêng `quiz_answers`, `conversation_summary` chỉ có khóa cục bộ: gửi kèm bảng cha (câu trả lời khớp theo `uid` của câu hỏi) |
| R11 | Bảng **sửa được sau khi tạo** có **`row_version`** (`Int`, bắt đầu 1, +1 mỗi lần sửa, cùng transaction với Outbox) | `users`, `conversations`, `messages`, `quiz_attempts`, `user_level_rewards`, `notifications`. Bảng còn lại chỉ thêm, khi gửi dùng `rowVersion = 1`. Server dựa vào số này để biết bản nào mới hơn (`05`, Mục 5.1) |
| R5 | Cột chỉ server dùng thì **không lưu** (`auth_user_id`, `fcm_token`, `created_by_admin`…) | Nhỏ gọn, không lộ dữ liệu thừa |
| R6 | Giá trị suy ra (derived) **không lưu**, tính khi đọc (ERD ghi rõ ở `quizzes`: `source`, `mode`, `total_questions`) | Dùng `COUNT`, `JOIN`, `@Relation` |
| R7 | Thời gian lưu `Long` (epoch millis UTC); mapper đổi từ chuỗi ISO 8601 của API | Sắp xếp và so sánh nhanh |
| R8 | Danh sách (`subjects`, `accepted_answers`) lưu **JSON `String`** qua `Converters` | Giống kiểu `jsonb` ở server |
| R9 | Trạng thái là `String` lấy từ `AppConstants` (không dùng `enum` của Room) | Giống giá trị server, dễ đọc khi debug |
| R10 | Toàn DB mã hóa **SQLCipher** (D8); đáp án (`correct_answer`) chỉ hiện trên UI sau khi người dùng trả lời câu đó | Bảo mật offline (F44) |

**Kiểu dữ liệu quy đổi**

| ERD (PostgreSQL) | Room (Kotlin) |
|---|---|
| `bigserial` / `bigint` | `Long` |
| `int` | `Int` |
| `varchar`, `text` | `String` |
| `uuid` | `String` (UUID dạng chuỗi) |
| `boolean` | `Boolean` |
| `numeric(5,2)`, `numeric(7,2)` | `Double` (điểm là bội của 10 nên không lo sai số) |
| `timestamptz` | `Long` (epoch millis UTC) |
| `jsonb` (danh sách) | `String` (JSON) + `TypeConverter` ⇒ `List<String>` |

**Danh sách 17 bảng** = 16 bảng server (cùng tên) + `outbox` — gồm 10 bảng cũ + 7 bảng mới

| Bảng Room | Entity | Bảng server | Khóa chính | Phục vụ |
|---|---|---|---|---|
| `users` | `ProfileEntity` | `users` (1 dòng) | `user_uid` (id Supabase Auth) | F02–F05, F33, F34, Home |
| `conversations` | `ConversationEntity` | `conversations` | **`local_id`** tự tăng | F15–F20, F46, F47 |
| `messages` | `MessageEntity` | `messages` | **`local_id`** tự tăng | F06–F15, F18, F46, F47 |
| `conversation_summary` *(mới)* | `ConversationSummaryEntity` | `conversation_summary` | `conversation_local_id` | Kiểm tra câu hỏi trùng, ngữ cảnh cho AI |
| `games` | `GameEntity` | `games` | **`local_id`** tự tăng *(đổi)* | F21–F23, F46 |
| `quizzes` | `QuizEntity` | `quizzes` | **`local_id`** tự tăng *(đổi)* | F21–F27, F46 |
| `questions` | `QuestionEntity` | `questions` | **`local_id`** tự tăng *(đổi)* | F24–F27 (chấm trên máy) |
| `quiz_attempts` | `QuizAttemptEntity` | `quiz_attempts` | **`local_id`** tự tăng | F27, F30, F46, F47 |
| `quiz_answers` | `QuizAnswerEntity` | `quiz_answers` | **`local_id`** tự tăng | F27, F30 |
| `xp_ledger` *(mới)* | `XpLedgerEntity` | `xp_ledger` | **`local_id`** tự tăng | F33, F34, F37 |
| `level_rewards` *(mới)* | `LevelRewardEntity` | `level_rewards` | `reward_id` (id server) | F35, F36 — danh mục reward |
| `user_level_rewards` *(mới)* | `UserLevelRewardEntity` | `user_level_rewards` | **`local_id`** tự tăng | F35, F36 — reward đã mở / đã nhận |
| `ai_usage_logs` *(mới)* | `AiUsageLogEntity` | `ai_usage_logs` | **`local_id`** tự tăng | Quota, F45, ADM03 |
| `app_settings` *(mới)* | `AppSettingEntity` | `app_settings` | `setting_key` | Cấu hình, prompt, giới hạn request |
| `notifications` | `NotificationEntity` | `notifications` | `uid` (server sinh) | F38–F41, F60 |
| `feedback` *(mới)* | `FeedbackEntity` | `feedback` | **`local_id`** tự tăng | F59 |
| `outbox` | `OutboxEntity` | — (**chỉ có ở app**) | **`local_id`** tự tăng | F46, F47 |

**Đối chiếu với ERD:** cả 16 bảng server đều có bảng **cùng tên** ở Room; chỉ `outbox` là riêng của app ⇒ **17 bảng**.

**Quy tắc khóa chính:** bảng nào **app tự tạo** (hội thoại, tin nhắn, game, câu hỏi, bài làm, XP, reward đã mở, nhật ký AI, phản hồi) dùng `local_id` tự tăng + `uid` sinh lúc tạo. Bảng server tạo dùng luôn khóa của server. Khi tải về, app tìm bản ghi theo `uid` rồi tra `local_id` của bảng cha theo `uid` cha. Tham số điều hướng `gameId`, `quizId` (Mục 7.2) nay mang `local_id`.

Cột **Nguồn** ở các bảng dưới: `ERD` = lấy từ cột cùng tên của ERD · `App` = chỉ có ở app.

#### `users` — `ProfileEntity` (đúng 1 dòng)

Hồ sơ và số liệu gamification của user đang đăng nhập. Tải về lúc đăng nhập (pull `profile`, Mục 8.3); sau đó **app tự cập nhật** (sửa hồ sơ, cộng XP, lên cấp) rồi backup.

| Cột Room | Kiểu | Nguồn | Ghi chú |
|---|---|---|---|
| `user_uid` | `String` PK | ERD `auth_user_id` | id Supabase Auth của user — cũng là `uid` khi đồng bộ `profile` |
| `email` | `String` | ERD | |
| `display_name` | `String?` | ERD | |
| `education_level` | `String?` | ERD | `THCS` \| `THPT` \| `DAIHOC` (F03). `null` ⇒ chưa onboarding ⇒ vào `profileSetupFragment` |
| `explanation_style` | `String?` | ERD | F05 |
| `subjects` | `String` (JSON) | ERD | F04, ví dụ `["MATH","PHYSICS"]` |
| `url_avt` | `String?` | ERD | Avatar (F35) |
| `total_xp` | `Long` | ERD | F33 — app tính lại = `SUM(xp_ledger.xp_amount)` mỗi lần cộng XP hoặc tải `xp` về |
| `level` | `Int` | ERD | F34 — `LevelCalculator(total_xp)` |
| `current_streak` | `Int` | ERD | Home, thông báo động viên — tính từ ngày có dòng `xp_ledger` |
| `longest_streak` | `Int` | ERD | |
| `updated_at` | `Long` | ERD | Thời điểm cập nhật gần nhất |
| `row_version` | `Int` | App | R11 |

**Không lưu:** `user_id` (id tự tăng của server, app không cần) · `fcm_token` (chỉ server cần; token chờ gửi nằm ở `SecureStorage`) · `role`, `status` (server chặn bằng 403) · `birth_date`, `is_minor`, `consent_status` (không chức năng MVP nào đọc/hiển thị — thêm khi làm F51 hoặc màn đồng ý GDPR/COPPA) · `created_at`.

#### `conversations` — `ConversationEntity`

| Cột Room | Kiểu | Nguồn | Ghi chú |
|---|---|---|---|
| `local_id` | `Long` PK, tự tăng | App | Khóa chính cục bộ (R4) |
| `uid` | `String` | ERD `uid` | UUID sinh lúc tạo, dùng chung với server (R4) |
| `title` | `String?` | ERD | |
| `subject` | `String?` | ERD | Môn AI nhận diện ở câu trả lời đầu (F08, F19) |
| `is_favorite` | `Boolean` | ERD | |
| `created_at` | `Long` | ERD | |
| `updated_at` | `Long` | ERD | Sắp xếp danh sách lịch sử |
| `row_version` | `Int` | App | R11 |
| `duplicate_of_local_id` | `Long?` | App | Câu đầu kèm ảnh/PDF soạn lúc offline: khi `SyncWorker` xử lý mà phát hiện trùng hội thoại cũ ⇒ popup (Mục 9.2) |

**Chỉ mục:** `UNIQUE(uid)` · `(updated_at)` · `(subject)`

#### `messages` — `MessageEntity`

| Cột Room | Kiểu | Nguồn | Ghi chú |
|---|---|---|---|
| `local_id` | `Long` PK, tự tăng | App | |
| `uid` | `String` | ERD `uid` | UUID sinh lúc tạo (R4) |
| `conversation_local_id` | `Long` FK → `conversations.local_id` | App | `ON DELETE CASCADE`. Khi gửi lên đổi thành `conversationUid` |
| `sender` | `String` | ERD | `user` \| `ai` |
| `content` | `String` | ERD | Câu hỏi hoặc câu trả lời (**Markdown**, hiển thị bằng Markwon, gồm cả các bước, khái niệm chính, lỗi thường gặp — ERD không có cột riêng) |
| `image_url` | `String?` | ERD | Đường dẫn tệp trong Supabase Storage (`<authUid>/<uid>.<đuôi>`); có sau khi upload |
| `bookmark` | `Boolean` | ERD | F18; mặc định `false` |
| `request_id` | `String?` | ERD | UUID, chỉ có ở tin nhắn của user |
| `request_state` | `String?` | ERD | `RECEIVED` \| `PROCESSING` \| `COMPLETED` \| `FAILED` (chỉ tin nhắn của user) — trạng thái **chờ AI trả lời**, không liên quan backup |
| `created_at` | `Long` | ERD | |
| `row_version` | `Int` | App | R11 — tăng khi đổi `bookmark` |
| `local_attachment_uri` | `String?` | App | Tệp ảnh/PDF lưu trong bộ nhớ app, gửi thẳng cho AI; `SyncWorker` upload lên Storage trước khi backup rồi điền `image_url` |

**Chỉ mục:** `UNIQUE(conversation_local_id, request_id)` (khớp `UNIQUE(conversation_id, request_id)` của ERD) · `(conversation_local_id, created_at)` · `(bookmark)` · `(request_state)` · `UNIQUE(uid)`

**Tìm kiếm offline (F17):** `content LIKE '%từ khóa%'` (MVP); nâng cấp sang FTS4 nếu chậm.

#### `conversation_summary` — `ConversationSummaryEntity` *(mới)*

App tự kiểm tra câu hỏi trùng và tự tạo ngữ cảnh cho AI nên cần bảng này.

| Cột Room | Kiểu | Nguồn | Ghi chú |
|---|---|---|---|
| `conversation_local_id` | `Long` PK, FK → `conversations.local_id` | App | `ON DELETE CASCADE` |
| `summary` | `String` | ERD | Luôn chứa đề bài gốc; cập nhật sau mỗi câu trả lời AI |
| `updated_at` | `Long` | ERD | |

#### `games` — `GameEntity`

App tự tạo (AI sinh câu hỏi, cần mạng) nên dùng `local_id` + `uid` (R4). Game, quiz, câu hỏi không sửa sau khi tạo ⇒ backup 1 lần dạng trọn gói (`game`).

| Cột Room | Kiểu | Nguồn | Ghi chú |
|---|---|---|---|
| `local_id` | `Long` PK, tự tăng | App | |
| `uid` | `String` | ERD `uid` | UUID sinh lúc tạo (R4) |
| `conversation_local_id` | `Long?` | App | Hội thoại nguồn; chỉ có khi `game_mode = PRACTICE`. Không đặt khóa ngoại cứng |
| `game_mode` | `String` | ERD | `STANDARD` \| `EXAM` \| `PRACTICE` |
| `topic` | `String?` | ERD | |
| `created_at` | `Long` | ERD | |

**Chỉ mục:** `UNIQUE(uid)` · `(created_at)` · `(conversation_local_id)`

#### `quizzes` — `QuizEntity`

| Cột Room | Kiểu | Nguồn | Ghi chú |
|---|---|---|---|
| `local_id` | `Long` PK, tự tăng | App | |
| `uid` | `String` | ERD `uid` | UUID sinh lúc tạo (R4) |
| `game_local_id` | `Long` FK → `games.local_id` | App | `ON DELETE CASCADE` |
| `title` | `String?` | ERD | "chủ đề + Màn 1/2/3" \| "Exam" \| "Practice" |
| `total_points` | `Double` | ERD | STANDARD 100/200/300; EXAM/PRACTICE = `SUM(questions.points)` |
| `time_limit_minutes` | `Int?` | ERD | Có giá trị ⇒ bài **có giờ** (EXAM); `null` ⇒ không giờ |
| `difficulty_quizzes` | `String` | ERD | `EASY` \| `MEDIUM` \| `HARD` \| `MIXED` |
| `xp_reward` | `Int` | ERD | XP khi hoàn thành màn (20/40/60/50) |
| `created_at` | `Long` | ERD | |

**Giá trị suy ra, không lưu (R6):** `source` (= `games.game_mode`), `mode` (= `time_limit_minutes` có/không), `question_type`, `total_questions` (= `COUNT(questions)`), điểm cao nhất và trạng thái "đã làm" (= truy vấn `quiz_attempts`).

**Chỉ mục:** `(game_local_id)` · `UNIQUE(uid)`

#### `questions` — `QuestionEntity`

Lưu **đủ để chấm trên máy** (OD-14).

| Cột Room | Kiểu | Nguồn | Ghi chú |
|---|---|---|---|
| `local_id` | `Long` PK, tự tăng | App | |
| `uid` | `String` | ERD `uid` | UUID sinh lúc tạo (R4) |
| `quiz_local_id` | `Long` FK → `quizzes.local_id` | App | `ON DELETE CASCADE` |
| `question_text` | `String` | ERD | |
| `question_type` | `String` | ERD | `MULTIPLE_CHOICE` \| `FILL_BLANK` \| `SHORT_ANSWER` |
| `option_a` … `option_d` | `String?` | ERD | Chỉ có với trắc nghiệm |
| `correct_answer` | `String` | ERD | **Không hiện trước khi người dùng trả lời** |
| `accepted_answers` | `String` (JSON) | ERD | Danh sách đáp án chấp nhận (điền chỗ trống, trả lời ngắn) |
| `explanation` | `String?` | ERD | Hiện ngay sau khi trả lời (F27) |
| `difficulty_questions` | `String` | ERD | Mỗi câu có độ khó riêng |
| `points` | `Double` | ERD | EASY 10 · MEDIUM 20 · HARD 30 |
| `position` | `Int` | ERD | Thứ tự hiển thị |

**Chỉ mục:** `(quiz_local_id, position)` · `UNIQUE(uid)`

#### `quiz_attempts` — `QuizAttemptEntity`

Tạo ngay khi **bắt đầu làm** (`IN_PROGRESS`), theo sơ đồ 05; nhờ vậy thoát app giữa chừng vẫn làm tiếp được.

| Cột Room | Kiểu | Nguồn | Ghi chú |
|---|---|---|---|
| `local_id` | `Long` PK, tự tăng | App | |
| `uid` | `String` | ERD `uid` | UUID sinh khi bắt đầu làm (R4) |
| `quiz_local_id` | `Long` FK → `quizzes.local_id` | App | `ON DELETE CASCADE`. Khi gửi lên đổi thành `quizUid` |
| `status` | `String` | ERD | `IN_PROGRESS` \| `DONE` |
| `score` | `Double?` | ERD | Điểm máy chấm — **kết quả chính thức** |
| `is_xp_rewarded` | `Boolean` | ERD | `true` ở lượt đầu của quiz (lượt được cộng XP `quiz` / `practice`); app tự đặt |
| `request_id` | `String` | ERD | Bằng `uid` (giữ cột cho khớp ERD) |
| `started_at` | `Long` | ERD | |
| `completed_at` | `Long?` | ERD | |
| `row_version` | `Int` | App | R11 — tăng khi tích "cần ôn lại" sau khi nộp |
| `xp_earned` | `Int?` | App | XP app cộng cho lượt này, để hiện "+N XP" (chi tiết nằm ở `xp_ledger`) |

**Trạng thái backup** không lưu thành cột: màn hình tra Outbox theo (`attempt`, `uid`) — còn dòng ⇒ "Chờ đồng bộ", không còn ⇒ "Đã đồng bộ" (Mục 6.2). Bài `IN_PROGRESS` chưa vào Outbox.

**Chỉ mục:** `UNIQUE(uid)` (khớp `UNIQUE(user_id, request_id)`) · `(quiz_local_id, status)`

**Dùng cho thống kê:** độ chính xác (D5) và thời gian ôn lại (D11) đều tính được từ `quiz_attempts` + `quiz_answers` mà không cần thêm cột.

#### `quiz_answers` — `QuizAnswerEntity`

| Cột Room | Kiểu | Nguồn | Ghi chú |
|---|---|---|---|
| `local_id` | `Long` PK, tự tăng | App | |
| `attempt_local_id` | `Long` FK → `quiz_attempts.local_id` | App | `ON DELETE CASCADE` |
| `question_local_id` | `Long` | App | `questions.local_id` (có chỉ mục, không khóa ngoại cứng) |
| `selected_answer` | `String?` | ERD | |
| `is_correct` | `Boolean` | ERD | Máy chấm bằng `QuizGrader` |
| `points_earned` | `Double` | ERD | |
| `need_remember` | `Boolean` | ERD | Người dùng tích để đánh dấu câu cần ôn lại; mặc định `false` |

**Chỉ mục:** `UNIQUE(attempt_local_id, question_local_id)`

#### `notifications` — `NotificationEntity`

| Cột Room | Kiểu | Nguồn | Ghi chú |
|---|---|---|---|
| `uid` | `String` PK | ERD `uid` | UUID do server sinh (R3) |
| `type` | `String` | ERD | `reminder` \| `quiz` \| `reward` \| `streak` \| `system` |
| `title` | `String` | ERD | |
| `body` | `String` | ERD | |
| `is_read` | `Boolean` | ERD | Field duy nhất app sở hữu: đổi ngay trong Room (+ `row_version`), backup qua Outbox `notification` |
| `sent_at` | `Long?` | ERD | Student chỉ thấy thông báo đã gửi |
| `created_at` | `Long` | ERD | |
| `row_version` | `Int` | App | R11 |

**Không lưu:** `user_id`, `created_by_admin`, `status`, `scheduled_at` (Student chỉ nhận thông báo `sent`).
**Chỉ mục:** `(is_read, sent_at)` — đếm chưa đọc cho badge chuông.

#### 6 bảng mới còn lại: `xp_ledger`, `level_rewards`, `user_level_rewards`, `ai_usage_logs`, `app_settings`, `feedback`

| Bảng — Entity | Cột | Dùng để |
|---|---|---|
| `xp_ledger` — `XpLedgerEntity` | `local_id` PK · `uid` · `source_type` (`chat` \| `practice` \| `quiz` \| `review` \| `retake`) · `source_ref_uid` (`uid` của tin nhắn / bài làm / hội thoại) · `xp_amount` · `created_at` | Nhật ký XP do app ghi; kiểm tra "1 lần/ngày" của `review`, `retake`; nguồn để tính `total_xp`, streak; backup để server tính bảng xếp hạng |
| `level_rewards` — `LevelRewardEntity` | `reward_id` PK (id server) · `level_required` · `reward_name` · `description?` · `reward_type` · `reward_value?` | Danh mục reward, đi kèm `GET /config` (server thắng); app **chỉ đọc** |
| `user_level_rewards` — `UserLevelRewardEntity` | `local_id` PK · `uid` · `reward_id` (→ `level_rewards`, unique) · `status` (`unclaimed` \| `claimed`) · `unlocked_at` · `claimed_at?` · `row_version` | App tạo dòng khi lên đủ cấp, đổi `claimed` khi nhận thưởng. Chưa có dòng ⇒ reward còn khóa |
| `ai_usage_logs` — `AiUsageLogEntity` | `local_id` PK · `uid` · `feature` · `provider` · `model` · `input_tokens` · `output_tokens` · `status` · `error_message?` · `created_at` | Đếm quota trong ngày; backup cho Admin theo dõi (ADM03) |
| `app_settings` — `AppSettingEntity` | `setting_key` PK · `setting_value` (JSON) · `updated_at` | Bản sao cấu hình của server, app **chỉ đọc** |
| `feedback` — `FeedbackEntity` | `local_id` PK · `uid` · `category` · `content` · `status` (`new` \| `processing` \| `done`) · `admin_note?` · `created_at` · `updated_at` | App tạo (`status = new`) rồi backup; `status`, `admin_note` do Admin đổi, tải về khi đồng bộ (code mẫu Mục 10) |

**Chỉ mục:** `xp_ledger (source_type, source_ref_uid, created_at)` · `ai_usage_logs (feature, created_at)` · `user_level_rewards UNIQUE(reward_id)` · `UNIQUE(uid)` ở cả 4 bảng có `uid`

**Không lưu:** `ai_usage_logs.cost_usd` (server tự tính từ số token khi nhận backup) · `level_rewards.quantity_remaining`, `created_at` (Mục 15, điểm 4) · `app_settings.description`, `updated_by` (chỉ Web Admin dùng).

**Khóa cấu hình trong `app_settings`** (Admin sửa trên Web Admin; chưa tải được thì dùng mặc định):

| Nhóm | Khóa | Mặc định |
|---|---|---|
| Giới hạn request | `quota.chat_per_day` · `quota.game_per_day` | 30 · 10 |
| Game | `game.max_questions` · `game.exam_minutes_per_question` | 20 · 1 |
| XP | `xp.level_thresholds` · `xp.stage_reward` | Lv2 = 100, Lv3 = 250, Lv4 = 500, Lv5 = 1000, sau đó ×2 · 20 / 40 / 60 / 50 |
| AI | `ai.primary_model` · `ai.fallback_model` · `ai.gemini_api_key` · `ai.openai_api_key` | Chốt ngày triển khai |
| Prompt | `prompt.chat` · `prompt.image_extract` · `prompt.improve` · `prompt.questions` · `prompt.insight` | Bản mặc định trong `AiPrompts` |
| Chặn nội dung (F45) | `abuse.blocked_keywords` | Danh sách rỗng |

Bản cấu hình đang có lưu ở khóa `config.version` trong `app_settings`, ghi cùng transaction với các setting khác.

**Outbox:** `OutboxEntity` là **danh sách bản ghi đang chờ backup**, mỗi bản ghi **tối đa 1 dòng**. Dòng chỉ nói "bản ghi nào"; nội dung được đọc từ Room **lúc gửi** (snapshot), nên sửa nhiều lần trước khi có mạng thì chỉ gửi 1 lần với trạng thái mới nhất.

| Cột | Ý nghĩa |
|---|---|
| `local_id` | PK tự tăng |
| `entity` | Loại dữ liệu: `profile` · `conversation` · `message` · `game` · `attempt` · `xp` · `ai_usage` · `user_reward` · `notification` · `feedback` — hằng số `AppConstants.SyncEntity` |
| `entity_uid` | `uid` của bản ghi cần backup (`profile` dùng `user_uid`) |
| `queued_version` | `row_version` mới nhất cần gửi (bảng chỉ thêm: 1) |
| `status` | `PENDING` → `SYNCING` → (gửi xong thì **xóa dòng**) / `FAILED` (`AppConstants.SyncState`) |
| `retry_count`, `last_error` | Số lần thử lại (lỗi 5xx, `RETRY`) · lỗi gần nhất để hiện "Báo lỗi" |
| `created_at`, `updated_at` | Cùng loại thì gửi theo `created_at` |

**Chỉ mục:** `UNIQUE(entity, entity_uid)` · `(status, created_at)`

| `entity` | Một dòng Outbox gửi gì |
|---|---|
| `profile` | Field hồ sơ + `level`, streak (để Admin xem) |
| `conversation` | Hội thoại + `conversation_summary` |
| `message` | 1 tin nhắn (cả câu hỏi lẫn câu trả lời AI); có tệp thì upload Storage trước |
| `game` | Game + các màn + câu hỏi (trọn gói) |
| `attempt` | Bài làm `DONE` + từng câu trả lời |
| `xp` · `ai_usage` | 1 dòng `xp_ledger` · 1 dòng `ai_usage_logs` |
| `user_reward` · `notification` · `feedback` | 1 dòng `user_level_rewards` · trạng thái đã đọc · 1 phản hồi |

Quy tắc:
1. **Ghi Outbox cùng 1 transaction Room** với dữ liệu thật, bằng `db.withTransaction { … }` trong Repository, qua đúng 1 hàm `outboxDao.enqueue(entity, uid, rowVersion)` (code mẫu Mục 6.5). Không ghi tách rời, vì app crash giữa chừng sẽ để lại dữ liệu không được backup.
2. **Thao tác của user xong ngay khi Room ghi xong**; app không chờ server. Backup chạy nền.
3. `enqueue` khi đã có dòng của bản ghi đó (kể cả đang `SYNCING` hay `FAILED`) ⇒ **cập nhật** `queued_version`, đưa về `PENDING`, `retry_count = 0`; chưa có ⇒ thêm dòng.
4. Gửi xong (`APPLIED` / `IGNORED`) ⇒ chỉ xóa dòng nếu `queued_version ≤ rowVersion vừa gửi`. Người dùng sửa tiếp **trong lúc đang gửi** ⇒ dòng ở lại, lượt sau gửi bản mới ⇒ không mất lần sửa nào.
5. Chỉ Repository dùng `OutboxDao` (ghi: các RepositoryImpl nghiệp vụ; đọc và cập nhật: `SyncRepositoryImpl`).
6. FCM token **không** qua Outbox: chỉ cần giữ token mới nhất, lưu chờ trong `SecureStorage`.

### 6.2 Hai loại trạng thái

Hai trạng thái **độc lập** nhau: câu hỏi chờ AI trả lời (không liên quan server) và bản ghi chờ backup.

**1. Câu hỏi chờ AI** — `MessageEntity.requestState`:

```
RECEIVED ──(có mạng: GetAiAnswerUseCase)──► PROCESSING ──(AI trả lời, đã ghi Room)──► COMPLETED
   ▲                                            │
   └────────────── lỗi mạng ────────────────────┘──(QUOTA_EXCEEDED / AI_UNAVAILABLE / nội dung bị chặn)──► FAILED
```

**2. Chờ backup** — `OutboxEntity.status` (màn hình tra Outbox theo `entity` + `uid` của bản ghi):

```
sửa Room ──► PENDING ──(SyncWorker lấy ra)──► SYNCING ──(APPLIED / IGNORED, không có bản sửa mới hơn)──► XÓA DÒNG = đã đồng bộ
               ▲                                │
               ├─ có bản sửa mới hơn ───────────┤  (queued_version > rowVersion đã gửi)
               ├─ lỗi mạng (không tính lần thử) ┤
               └─ 5xx / RETRY (retryCount + 1) ─┘──(REJECTED, hoặc retryCount > MAX_RETRY)──► FAILED
```

| Trạng thái | Hiển thị |
|---|---|
| `RECEIVED` | Icon đồng hồ — "Sẽ gửi khi có mạng" |
| `PROCESSING` | Icon xoay — AI đang trả lời |
| Có dòng Outbox `PENDING` / `SYNCING` | Icon đồng hồ / xoay — "Chờ đồng bộ" |
| Không có dòng Outbox | Icon tích — "Đã đồng bộ" |
| Dòng Outbox `FAILED` | Icon cảnh báo + nút "Thử lại" |

Nút "Thử lại": câu hỏi `FAILED` ⇒ gọi lại `GetAiAnswerUseCase`; dòng Outbox `FAILED` ⇒ về `PENDING` (`retryCount = 0`) rồi `SyncScheduler.enqueue()`.

### 6.3 Mở database bằng SQLCipher

```kotlin
// trong di/AppModule.kt
@Provides @Singleton
fun provideDatabase(@ApplicationContext context: Context, secureStorage: SecureStorage): AppDatabase {
    System.loadLibrary("sqlcipher")
    val passphrase = secureStorage.getOrCreateDbPassphrase()          // sinh ngẫu nhiên 1 lần, lưu mã hóa
    return Room.databaseBuilder(context, AppDatabase::class.java, "ai_study_mentor.db")
        .openHelperFactory(SupportOpenHelperFactory(passphrase))
        .build()
}
```

### 6.4 Áp dụng dữ liệu tải về — không ghi đè dữ liệu chưa backup

Handler của từng loại (`repository/sync/`) áp dụng mỗi `SyncItemDto` theo đúng thứ tự:

| # | Trường hợp | Làm gì |
|---|---|---|
| 1 | Máy chưa có `uid` này | Thêm mới. Tra `local_id` của bảng cha theo `…Uid`; **chưa có cha ⇒ dừng loại này**, không lưu con trỏ, lượt sau lấy lại |
| 2 | Có, và Outbox **còn dòng** của bản ghi này | **Giữ bản máy** (sẽ được push lên); chỉ nhận field server sở hữu |
| 3 | Có, Outbox không còn dòng, `rowVersion` về **≥** bản máy | Ghi đè bằng bản server ⇒ 2 máy cùng sửa sẽ về cùng dữ liệu |
| 4 | Có, `rowVersion` về **<** bản máy | Bỏ qua |
| 5 | `deleted = true` | Xóa ở máy, trừ trường hợp 2 |

- **Field server sở hữu luôn lấy từ server:** `status`, `admin_note` của `feedback`; nội dung `notifications` (trừ `is_read`). `app_settings`, `level_rewards` thay toàn bộ khi `GET /config` trả `changed: true`.
- **Không dùng `OnConflictStrategy.REPLACE` cho bảng cha** (`conversations`, `games`, `quizzes`). `REPLACE` xóa dòng cũ rồi chèn lại, kích hoạt `ON DELETE CASCADE` và **xóa luôn tin nhắn / bài làm con**. Dùng `UPDATE` theo `uid`.
- Mỗi trang pull áp dụng trong **1 transaction**, commit xong mới lưu con trỏ `nextAfter`. App tắt giữa chừng thì lượt sau tải lại trang đó — áp dụng lại không sao vì đi theo `uid` + `rowVersion`.
- Sau khi nhận `xp`: tính lại `total_xp`, `level`, streak từ `xp_ledger`.

### 6.5 Mẫu code Entity

```kotlin
@Entity(
    tableName = "messages",
    foreignKeys = [ForeignKey(
        entity = ConversationEntity::class,
        parentColumns = ["local_id"], childColumns = ["conversation_local_id"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [
        Index(value = ["conversation_local_id", "request_id"], unique = true),   // = UNIQUE(conversation_id, request_id)
        Index(value = ["conversation_local_id", "created_at"]),
        Index(value = ["uid"], unique = true),
        Index(value = ["bookmark"]), Index(value = ["request_state"])
    ]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,
    val uid: String = UUID.randomUUID().toString(),                  // định danh với server, không đổi (R4)
    @ColumnInfo(name = "conversation_local_id") val conversationLocalId: Long,
    val sender: String,                                            // user | ai
    val content: String,
    @ColumnInfo(name = "image_url") val imageUrl: String? = null,
    val bookmark: Boolean = false,
    @ColumnInfo(name = "request_id") val requestId: String? = null,
    @ColumnInfo(name = "request_state") val requestState: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "row_version") val rowVersion: Int = 1,       // +1 khi đổi bookmark (R11)
    @ColumnInfo(name = "local_attachment_uri") val localAttachmentUri: String? = null   // chỉ có ở app
)
```

```kotlin
@Entity(
    tableName = "quiz_attempts",
    foreignKeys = [ForeignKey(entity = QuizEntity::class, parentColumns = ["local_id"],
        childColumns = ["quiz_local_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["uid"], unique = true), Index(value = ["quiz_local_id", "status"])]
)
data class QuizAttemptEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,
    val uid: String = UUID.randomUUID().toString(),
    @ColumnInfo(name = "quiz_local_id") val quizLocalId: Long,
    val status: String,                                             // IN_PROGRESS | DONE
    val score: Double? = null,
    @ColumnInfo(name = "is_xp_rewarded") val isXpRewarded: Boolean = false,
    @ColumnInfo(name = "request_id") val requestId: String = uid,  // = uid, giữ cho khớp ERD
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "completed_at") val completedAt: Long? = null,
    @ColumnInfo(name = "row_version") val rowVersion: Int = 1,
    @ColumnInfo(name = "xp_earned") val xpEarned: Int? = null
)
```

```kotlin
@Entity(
    tableName = "outbox",
    indices = [Index(value = ["entity", "entity_uid"], unique = true), Index(value = ["status", "created_at"])]
)
data class OutboxEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,
    val entity: String,                                             // profile | conversation | message | …
    @ColumnInfo(name = "entity_uid") val entityUid: String,
    @ColumnInfo(name = "queued_version") val queuedVersion: Int,
    val status: String,                                             // PENDING | SYNCING | FAILED
    @ColumnInfo(name = "retry_count") val retryCount: Int = 0,
    @ColumnInfo(name = "last_error") val lastError: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

@Dao
interface OutboxDao {
    @Query("SELECT * FROM outbox WHERE entity = :entity AND entity_uid = :uid")
    suspend fun find(entity: String, uid: String): OutboxEntity?

    @Insert suspend fun insert(row: OutboxEntity)

    @Query("UPDATE outbox SET queued_version = :version, status = 'PENDING', retry_count = 0, updated_at = :now WHERE local_id = :id")
    suspend fun requeue(id: Long, version: Int, now: Long)

    /** Gửi xong: chỉ xóa khi không có bản sửa mới hơn. Trả 0 ⇒ còn bản mới, gửi lượt sau */
    @Query("DELETE FROM outbox WHERE local_id = :id AND queued_version <= :sentVersion")
    suspend fun deleteIfSent(id: Long, sentVersion: Int): Int

    /** Hàm DUY NHẤT để xếp hàng backup — gọi BÊN TRONG db.withTransaction của Repository */
    suspend fun enqueue(entity: String, uid: String, version: Int, now: Long = System.currentTimeMillis()) {
        val row = find(entity, uid)
        if (row == null) insert(OutboxEntity(entity = entity, entityUid = uid, queuedVersion = version,
                                             status = AppConstants.SyncState.PENDING, createdAt = now, updatedAt = now))
        else requeue(row.localId, version, now)
    }
    // + markSyncing, markPending, markFailed, countPending, observeState(entity, uid)…
}
```

```kotlin
// core: Converters — danh sách ⇄ JSON (subjects, accepted_answers)
class Converters {
    @TypeConverter fun fromList(list: List<String>): String = AppJson.encodeToString(list)
    @TypeConverter fun toList(json: String): List<String> = AppJson.decodeFromString(json)
}
```

---

## 7. Màn hình & điều hướng

### 7.1 Danh sách màn hình

| Package | Màn hình | Chức năng | ViewModel dùng UseCase |
|---|---|---|---|
| `auth` | `LoginFragment` | F02 đăng nhập | `LoginUseCase` |
| | `RegisterFragment` | F01, F42 (thanh độ mạnh mật khẩu) | `RegisterUseCase` |
| | `ForgotPasswordFragment` | F02 quên mật khẩu (email đặt lại) | `ResetPasswordUseCase` |
| | `MfaVerifyFragment` | F43 nhập mã TOTP | `VerifyMfaUseCase` |
| `profile` | `ProfileSetupFragment` | F03–F05 (lần đầu đăng nhập + chỉnh sửa) | `GetProfileUseCase`, `SaveProfileUseCase` |
| | `ProfileFragment` | Hồ sơ, bật/tắt 2FA, mở Phản hồi, đăng xuất | `GetProfileUseCase`, `ToggleMfaUseCase`, `LogoutUseCase` |
| `home` | `HomeFragment` | XP/level/streak, lối tắt Hỏi AI, Game, chủ đề nên ôn | `GetHomeSummaryUseCase`, `GetSyncStatusUseCase`, `SyncAllUseCase` |
| `chat` | `ChatFragment` | F06–F14: hỏi text/ảnh, câu trả lời từng bước, khái niệm chính, lỗi thường gặp, câu hỏi gợi ý, cải thiện câu trả lời, nút "Luyện tập thêm" | `ObserveMessagesUseCase`, `CheckDuplicateQuestionUseCase`, `AttachFileUseCase`, `AskQuestionUseCase`, `GetAiAnswerUseCase`, `ImproveAnswerUseCase`, `CreatePracticeFromChatUseCase` |
| | `DuplicateQuestionDialog` | Popup "Mở hội thoại cũ / Tiếp tục hội thoại mới" | (dùng `ChatViewModel`) |
| | `PracticeSetupDialog` | Chọn độ khó, loại câu hỏi, số câu (≤ 20) | (dùng `ChatViewModel`) |
| `history` | `HistoryFragment` | F16, F17, F19, F20: danh sách, tìm kiếm, lọc môn, chủ đề thường gặp | `SearchHistoryUseCase`, `ReviewConversationUseCase` |
| | `BookmarkFragment` | F18: câu trả lời đã đánh dấu | `GetBookmarksUseCase`, `ToggleBookmarkUseCase` |
| `game` | `GameListFragment` + `CreateGameDialog` | F21–F23: thư viện game, tạo STANDARD/EXAM | `GetGameLibraryUseCase`, `CreateGameUseCase` |
| | `StageListFragment` | Các màn của 1 game, điểm cao nhất, trạng thái đồng bộ | `GetGameStagesUseCase` |
| | `QuizPlayFragment` | F24–F27: làm bài 3 loại câu hỏi, phản hồi ngay, đồng hồ EXAM | `GetQuizUseCase`, `StartQuizUseCase`, `AnswerQuestionUseCase`, `SubmitQuizUseCase` |
| | `QuizResultFragment` | Điểm, XP nhận được, xem lại đáp án, trạng thái đồng bộ | `ObserveAttemptUseCase` |
| `progress` | `ProgressFragment` | F28–F32: biểu đồ, độ chính xác, nhận xét AI | `GetProgressSummaryUseCase`, `GetInsightsUseCase` |
| `gamification` | `RewardFragment` | F35, F36: avatar, theme, huy hiệu, nhận thưởng | `GetXpStatusUseCase`, `GetRewardsUseCase`, `ClaimRewardUseCase` |
| | `LeaderboardFragment` | F37: top 50 tuần + hạng của tôi | `GetLeaderboardUseCase` |
| `notification` | `NotificationFragment` | F60: hộp thư, đánh dấu đã đọc | `ObserveNotificationsUseCase`, `RefreshNotificationsUseCase`, `MarkNotificationReadUseCase` |
| `feedback` | `FeedbackFragment` | F59: gửi phản hồi / báo câu trả lời AI chưa đúng | `SendFeedbackUseCase` |

**Quy tắc:** 1 Fragment ↔ 1 ViewModel. Dialog dùng chung ViewModel của Fragment mở nó (`by viewModels({ requireParentFragment() })`).

### 7.2 Điều hướng

```
MainActivity (Single Activity, BottomNav ẩn ở auth/profileSetup)
│
├── loginFragment ─► registerFragment · forgotPasswordFragment · mfaVerifyFragment
├── profileSetupFragment                         (lần đầu: chưa có educationLevel)
│
└── BottomNav
    ├── homeFragment ─► chatFragment (FAB "Hỏi AI") · rewardFragment · leaderboardFragment · notificationFragment (chuông)
    ├── historyFragment ─► chatFragment(conversationLocalId) · bookmarkFragment
    ├── gameListFragment ─► stageListFragment(gameId) ─► quizPlayFragment(quizId) ─► quizResultFragment(attemptLocalId)
    ├── progressFragment
    └── profileFragment ─► profileSetupFragment · feedbackFragment
```

- Dùng **1 file** `nav_main.xml` cho cả app; truyền tham số bằng `bundleOf("quizId" to id)`, đọc bằng `requireArguments().getLong("quizId")` (tên key đặt trong `AppConstants.NavArgs`).
- `MainViewModel` (dùng `ObserveSessionUseCase` + `GetProfileUseCase`) quyết định màn hình đầu: chưa đăng nhập ⇒ `loginFragment`; đăng nhập nhưng chưa có `educationLevel` ⇒ `profileSetupFragment`; còn lại ⇒ `homeFragment`.
- `MainViewModel` theo dõi `observeSessionUseCase()` (Flow trạng thái phiên), `MainActivity` collect: phiên hết hạn / đăng xuất ⇒ xóa back stack, về `loginFragment`.
- Bấm thông báo push ⇒ `MainActivity` nhận extra `open = notifications` ⇒ mở `notificationFragment`.

---

## 8. Đồng bộ App-first — `SyncWorker`

App ghi Room trước, xong thao tác ngay. Server chỉ nhận **backup**, trả lại dữ liệu khi **khôi phục** và cấp **cấu hình**. Hợp đồng API đầy đủ: `05`, Mục 5. Phía app có 3 thứ bảo đảm không mất dữ liệu:

| Cơ chế | Ở đâu | Chặn được |
|---|---|---|
| `uid` + `row_version` + Outbox 1 dòng / bản ghi, nội dung đọc lúc gửi | Mục 6.1 | Ghi trùng khi gửi lại; mất lần sửa xảy ra trong lúc đang gửi |
| Áp dụng dữ liệu tải về theo `uid`, giữ bản máy khi còn dòng Outbox | Mục 6.4 | Bản server đè dữ liệu chưa backup |
| Không xóa Room khi còn dữ liệu chưa backup, trừ khi người dùng đồng ý | Mục 8.3 | Mất dữ liệu khi hết phiên, bị khóa, đăng xuất |

### 8.1 Khi nào chạy

| Thời điểm | Ai gọi `SyncScheduler.enqueue()` |
|---|---|
| Vừa ghi Outbox, hoặc có câu hỏi `RECEIVED` chưa trả lời được | Các `RepositoryImpl` nghiệp vụ |
| Đăng nhập xong (khôi phục phần còn lại ở nền) | `ISyncRepository.loadAfterLogin()` |
| Có FCM token mới · nhận push FCM (thông báo mới, Admin trả lời phản hồi) | `AppFirebaseMessagingService` |
| Mở app | `MainActivity.onCreate` |
| Kéo làm mới / "Đồng bộ ngay" | `SyncAllUseCase` ⇒ `ISyncRepository.requestSync()` |
| Mất mạng rồi có lại | WorkManager tự chạy work đang chờ (điều kiện `NetworkType.CONNECTED`) |

```kotlin
// sync/SyncScheduler.kt
class SyncScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    fun enqueue() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        // APPEND_OR_REPLACE: đang chạy thì xếp thêm 1 lượt sau đó ⇒ thay đổi ghi trong lúc worker chạy không bị bỏ quên
        WorkManager.getInstance(context).enqueueUniqueWork("sync", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}
```

### 8.2 Worker làm gì (theo thứ tự)

```
SyncWorker.doWork()                                     — unique work "sync" ⇒ mỗi lúc chỉ 1 worker chạy
  0. DỌN     Outbox SYNCING ⇒ PENDING (lượt trước bị tắt giữa chừng) · tin nhắn PROCESSING treo ⇒ RECEIVED
  1. CẤU HÌNH  refreshConfig(): GET /config?version=<config.version đang có>
               ├─ changed ⇒ ghi app_settings + level_rewards + config.version (1 transaction)
               ├─ giữ latestSeq (trong bộ nhớ, chỉ dùng cho bước 5 của lượt này)
               └─ 403 ACCOUNT_LOCKED ⇒ báo "Tài khoản đã bị khóa", về màn đăng nhập, GIỮ Room (Mục 8.3), dừng
  2. FCM     sendPendingFcmToken(): PUT /me/fcm-token  (token chờ nằm ở SecureStorage)
  3. HỎI AI  mỗi tin nhắn RECEIVED: getAiAnswerUseCase(messageLocalId)            ─► Gemini / OpenAI (trực tiếp)
               ├─ chưa có khóa AI (chưa tải được cấu hình) ⇒ giữ RECEIVED
               └─ câu đầu kèm ảnh/PDF chưa kiểm tra trùng: kiểm tra trước — trùng ⇒ lưu duplicate_of_local_id,
                  DỪNG hội thoại này (popup hiện khi user mở hội thoại — Mục 9.2)
               (đặt trước PUSH để câu trả lời mới được backup ngay trong lượt này)
  4. PUSH    pushOutbox() — lặp tới khi hết PENDING hoặc chỉ còn mục RETRY:
               a. tin nhắn có local_attachment_uri mà chưa có image_url:
                  StorageClient.upload(<authUid>/<uid>.<đuôi>, upsert = true) ⇒ điền image_url  ─► Supabase Storage
                  lỗi ⇒ để dòng này PENDING, lượt sau
               b. lấy ≤ 100 dòng PENDING, sắp theo thứ tự loại (cha trước con: AppConstants.SyncEntity.ORDER) rồi
                  created_at ⇒ đổi SYNCING
               c. mỗi dòng: handler.loadChange(uid) dựng snapshot từ Room (rowVersion hiện tại)
                  bản ghi không còn (bản nháp đã xóa) ⇒ xóa dòng Outbox
               d. POST /sync/push  — cha và con đi CÙNG lô vì con trỏ tới cha bằng uid
               e. mỗi kết quả:
                    APPLIED / IGNORED ⇒ deleteIfSent(id, rowVersion đã gửi); trả 0 (có bản sửa mới hơn) ⇒ PENDING
                    RETRY             ⇒ PENDING, retryCount + 1
                    REJECTED          ⇒ FAILED + last_error ("Báo lỗi" trên màn hình)
  5. PULL    pullAll(latestSeq) — từng loại theo thứ tự cha → con:
               profile ─► conversation ─► message ─► game ─► attempt ─► xp ─► ai_usage ─► user_reward
               ─► notification ─► feedback
               BỎ QUA loại có latestSeq ≤ pull_cursor.loại (server không có gì mới) ⇒ lượt không có gì mới
               chỉ tốn 1 request ở bước 1
               lặp: GET /sync/pull?entity=<loại>&after=<pull_cursor.loại>
                    ⇒ handler.applyPulled(...) cả trang trong 1 transaction (Mục 6.4) ⇒ lưu pull_cursor.loại = nextAfter
                    ⇒ hasMore = false thì sang loại kế
               gặp bản ghi con chưa có cha ⇒ dừng loại đó, GIỮ con trỏ (lượt sau lấy lại)
  6. KẾT THÚC  lưu last_sync_at
               ├─ lỗi mạng  ⇒ dòng đang SYNCING về PENDING (không tăng retryCount) ⇒ Result.retry()  (backoff)
               ├─ lỗi 5xx   ⇒ retryCount + 1, về PENDING; vượt MAX_RETRY (5) ⇒ FAILED ⇒ Result.retry()
               ├─ 401       ⇒ supabase-kt không làm mới được phiên ⇒ về màn đăng nhập, GIỮ Room ⇒ Result.success()
               └─ còn mục RETRY ⇒ Result.retry() · hết việc ⇒ Result.success()
```

> Server **không gọi AI, không chấm lại, không tính XP**: chỉ lưu bản sao theo `uid` + `rowVersion` và trả lại khi app pull (`05`, Mục 5).

### 8.3 Đăng nhập, đăng xuất — không mất dữ liệu

`SecureStorage` giữ `owner_uid` (user đang sở hữu dữ liệu trong Room). Room chỉ bị xóa ở 2 chỗ trong bảng dưới.

| Tình huống | App làm |
|---|---|
| **Đăng nhập** (cần mạng) | 1. Supabase Auth (+ 2FA) ⇒ có `authUid` · 2. `prepareForUser(authUid)`: khác `owner_uid` ⇒ còn dòng Outbox thì hỏi "Máy còn N mục chưa sao lưu của tài khoản khác, tiếp tục sẽ xóa"; đồng ý ⇒ **xóa con trỏ pull trước, rồi `clearAllTables()`**, lưu `owner_uid` mới · 3. `loadAfterLogin()`: `GET /config` (bản đủ, lỗi mạng thì dùng bản đang có / mặc định) ⇒ pull `profile` (lỗi ⇒ báo thử lại) ⇒ vào màn hình · 4. `requestSync()`: `SyncWorker` khôi phục các loại còn lại ở nền |
| **Phiên hết hạn / 401** | supabase-kt tự làm mới token; không được ⇒ về màn đăng nhập, **giữ Room và Outbox**. Đăng nhập lại đúng user ⇒ đồng bộ tiếp như chưa có gì |
| **Tài khoản bị khóa / 403** | Báo, về màn đăng nhập, **giữ Room** (Admin mở khóa thì đồng bộ tiếp) |
| **Bấm "Đăng xuất"** | Còn dòng Outbox ⇒ chạy đồng bộ ngay (có mạng); vẫn còn ⇒ hỏi "Còn N mục chưa sao lưu sẽ mất. Vẫn đăng xuất?" ⇒ đồng ý mới đăng xuất + xóa con trỏ + `clearAllTables()` |
| **Gỡ app / đổi máy** | Đã backup ⇒ về lại qua pull khi đăng nhập. Chưa backup ⇒ mất — giới hạn của offline-first; Home luôn hiện số mục chờ (`GetSyncStatusUseCase`) để người dùng biết |

Thứ tự "xóa con trỏ trước, xóa Room sau": app tắt giữa 2 bước thì con trỏ đã về 0 ⇒ lần sau tải lại đủ. Làm ngược lại có thể để Room trống mà con trỏ vẫn ở cuối ⇒ không bao giờ tải lại.

### 8.4 `ISyncHandler` — 1 lớp / 1 loại dữ liệu

`SyncRepositoryImpl` không biết chi tiết từng bảng; mỗi loại dữ liệu có 1 handler trong `data/repository/sync/` (giống `Services/Sync/Handlers/` của server). Thêm loại dữ liệu mới = thêm 1 handler + 1 dòng `@IntoSet`, không sửa `SyncRepositoryImpl`.

```kotlin
// data/repository/sync/ISyncHandler.kt
interface ISyncHandler {
    val entity: String                                            // AppConstants.SyncEntity.*
    /** PUSH: dựng snapshot từ Room; null nếu bản ghi không còn */
    suspend fun loadChange(uid: String): SyncChangeDto?
    /** PULL: áp dụng 1 bản ghi theo Mục 6.4; false = chưa có bản ghi cha ⇒ dừng loại này */
    suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean
}

// data/remote/dto/sync/ — cùng tên với DTOs/Sync/ của server
@Serializable data class SyncChangeDto(val entity: String, val uid: String, val rowVersion: Int,
                                       val deleted: Boolean = false, val data: JsonElement)
@Serializable data class SyncPushRequestDto(val changes: List<SyncChangeDto>)
@Serializable data class SyncChangeResultDto(val entity: String, val uid: String, val status: String, val errorCode: String? = null)
@Serializable data class SyncPushResultDto(val results: List<SyncChangeResultDto>)
@Serializable data class SyncItemDto(val uid: String, val rowVersion: Int, val deleted: Boolean = false,
                                     val seq: Long, val data: JsonElement)
@Serializable data class SyncPullResponseDto(val items: List<SyncItemDto>, val nextAfter: Long, val hasMore: Boolean)
```

```kotlin
// SyncRepositoryImpl.pushOutbox() — phần ghi nhận kết quả (bước 4e)
response.results.forEach { r ->
    val sent = sentRows.getValue(r.entity to r.uid)           // dòng Outbox + rowVersion đã gửi
    when (r.status) {
        PushStatus.APPLIED, PushStatus.IGNORED ->
            if (outboxDao.deleteIfSent(sent.localId, sent.rowVersion) == 0) outboxDao.markPending(sent.localId)
        PushStatus.RETRY    -> outboxDao.markRetry(sent.localId, r.errorCode)        // PENDING + retryCount + 1
        PushStatus.REJECTED -> outboxDao.markFailed(sent.localId, r.errorCode)
    }
}
```

---

## 9. Luồng xử lý mẫu

### 9.1 Đăng nhập (F02)

```
LoginFragment ──btnLogin──► LoginViewModel.login(email, password)
   ├─ ViewModel kiểm tra email/mật khẩu không rỗng ─ sai ⇒ UiState.Error
   ├─ loginUseCase(email, password)
   │    ├─ authRepository.signIn(email, password)      ─► Supabase Auth (lưu session mã hóa qua SecureSessionManager)
   │    │     └─ tài khoản bật 2FA ⇒ trả MfaRequired ⇒ ViewModel điều hướng mfaVerifyFragment
   │    ├─ syncRepository.prepareForUser(authUid)       ─ khác user trước: còn mục chưa backup ⇒ OtherUserPending(n)
   │    │                                                 ⇒ hỏi lại; đồng ý ⇒ xóa con trỏ rồi xóa Room (Mục 8.3)
   │    └─ syncRepository.loadAfterLogin()
   │          ├─ GET /api/v1/config (bản đủ)            ─► app_settings, level_rewards  (lỗi mạng ⇒ dùng bản đang có)
   │          ├─ GET /api/v1/sync/pull?entity=profile    ─► ProfileDao  (lỗi ⇒ UiState.Error "Thử lại")
   │          ├─ 403 ACCOUNT_LOCKED ⇒ authRepository.signOut() + báo "Tài khoản đã bị khóa"
   │          └─ requestSync()                            ─► SyncWorker khôi phục các loại còn lại ở nền
   └─ UiState.Success(profile) ─► Fragment điều hướng: chưa có educationLevel ⇒ profileSetup, ngược lại ⇒ home
```

### 9.2 Hỏi AI (F06–F15, F47)

```
ChatFragment ──btnSend──► ChatViewModel.send(text, fileUri?)
  1. Có ảnh/PDF: attachFileUseCase(uri) kiểm tra JPG/PNG/PDF < 5 MiB ⇒ lưu tệp vào bộ nhớ app ⇒ localUri
  2. Câu đầu của hội thoại mới:
       checkDuplicateQuestionUseCase(text | localUri) ─ so với conversation_summary trong Room (chạy được offline)
            (ảnh/PDF: AI đọc chữ trước — mất mạng ⇒ bỏ qua, SyncWorker kiểm tra sau — Mục 8.2)
       trùng ⇒ hiện DuplicateQuestionDialog
         ├─ "Mở hội thoại cũ"       ⇒ điều hướng tới hội thoại cũ, KHÔNG gửi
         └─ "Tiếp tục hội thoại mới" ⇒ đi tiếp bước 3
  3. askQuestionUseCase(conversationLocalId, text, localUri) ⇒ chatRepository.saveQuestion(...)
       └─ Room: MessageEntity (requestId = UUID, requestState = RECEIVED) ⇒ trả messageLocalId
  4. getAiAnswerUseCase(messageLocalId)
       ├─ Offline ⇒ giữ RECEIVED, chatRepository hẹn SyncScheduler  ("Sẽ gửi khi có mạng")
       ├─ Online: message PROCESSING ⇒ aiRepository.ask(...)   ─► quota ─► prompt ─► Gemini (lỗi ⇒ OpenAI) — Mục 4.1
       │     ├─ lỗi mạng ⇒ message về RECEIVED, chatRepository hẹn SyncScheduler
       │     └─ QUOTA_EXCEEDED / AI_UNAVAILABLE ⇒ message FAILED + trả AppResult.Error
       ├─ chatRepository.saveAnswer(...) — 1 transaction Room: message COMPLETED + tin nhắn AI + summary
       │     + subject (câu đầu) + Outbox `message` ×2, `conversation` ⇒ SyncScheduler.enqueue()  (backup chạy nền)
       └─ gamificationRepository.addXp("chat", messageLocalId, 5)
  5. ChatFragment luôn hiển thị từ observeMessagesUseCase(id) ⇒ chatRepository.observeMessages(id) (Room Flow)
       ⇒ tin nhắn chờ, câu trả lời AI tự hiện ra khi Room thay đổi
```

Câu đầu kèm ảnh/PDF soạn lúc offline mà `SyncWorker` phát hiện trùng (`duplicate_of_local_id != null`) ⇒ khi mở `ChatFragment`, hiện ngay `DuplicateQuestionDialog`: "Mở hội thoại cũ" thì xóa bản nháp cục bộ; "Tiếp tục" thì xóa cờ trùng và gọi `getAiAnswerUseCase`.

### 9.3 Làm bài và đồng bộ (F21–F27)

```
CreateGameDialog ─► GameListViewModel.create(...) ─► createGameUseCase(CreateGameRequestDto)
     ├─ kiểm tra topic, số câu ≤ game.max_questions (configRepository) ⇒ dựng danh sách màn
     ├─ mỗi màn: aiRepository.generateQuestions(...)         ─► quota game_per_day ─► Gemini (lỗi ⇒ OpenAI)
     └─ gameRepository.saveBundle(game, quizzes, questions)  (1 transaction Room + Outbox `game`) ⇒ SyncScheduler.enqueue()

QuizPlayFragment ─► QuizPlayViewModel.load(quizId) ─► getQuizUseCase(quizId) ─► gameRepository.getQuizWithQuestions(quizId) (Room)
  bắt đầu làm: startQuizUseCase(quizId) ⇒ gameRepository.startAttempt(quizId)
     └─ ghi QuizAttemptEntity (uid = UUID, status = IN_PROGRESS, startedAt) — chưa vào Outbox
  mỗi câu: viewModel.answer(questionId, answer)
     └─ answerQuestionUseCase(question, answer) ─► QuizGrader.isCorrect(question, answer) ⇒ hiện đúng/sai + explanation ngay   (F27)
          └─ gameRepository.saveAnswer(...): ghi QuizAnswerEntity (selected_answer, is_correct, points_earned)
  nộp bài / hết giờ EXAM: viewModel.submit()
     └─ submitQuizUseCase(attemptLocalId): score = SUM(points_earned)
          ├─ gameRepository.submitAttempt(...) — 1 transaction Room: attempt (status = DONE, score, completedAt)
          │                                      + Outbox `attempt` ⇒ SyncScheduler.enqueue()
          └─ gamificationRepository.addXp(...) — lượt đầu: xp_reward của màn (Practice: 5 × câu đúng); làm lại: 2 XP (1 lần/quiz/ngày)
  ─► QuizResultFragment(attemptLocalId) đọc observeAttemptUseCase(id): điểm, XP nhận được, icon "Chờ đồng bộ"
  ─► SyncWorker backup xong ⇒ dòng Outbox bị xóa ⇒ icon đổi "Đã đồng bộ" (điểm và XP không đổi) ⇒ màn kết quả tự cập nhật (Room Flow)
```

```kotlin
// utils/QuizGrader.kt — nơi chấm DUY NHẤT của hệ thống (server không chấm lại)
object QuizGrader {
    fun isCorrect(question: QuestionEntity, answer: String): Boolean = when (question.questionType) {
        AppConstants.QuestionType.MULTIPLE_CHOICE -> answer.trim().equals(question.correctAnswer.trim(), ignoreCase = true)
        else -> normalize(answer) in (listOf(question.correctAnswer) + question.acceptedAnswers).map(::normalize)
    }

    fun normalize(text: String): String =
        Normalizer.normalize(text.trim().lowercase().replace('đ', 'd'), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")      // bỏ dấu tiếng Việt
            .replace(Regex("\\s+"), " ")         // gộp khoảng trắng
}
```

### 9.4 Nhận thông báo (F38–F41, F60)

```
Backend (Hangfire / Admin) ─► FCM ─► AppFirebaseMessagingService.onMessageReceived
   ├─► NotificationHelper.show(title, body, type)  ─ channel theo type: reminder · mistake · motivation · summary · system
   │    └─ bấm thông báo ⇒ MainActivity (extra open=notifications) ⇒ NotificationFragment
   └─► SyncScheduler.enqueue() ⇒ SyncWorker pull `notification` ⇒ NotificationDao
NotificationFragment ─► ObserveNotificationsUseCase (Room Flow) — kéo làm mới ⇒ refreshNotificationsUseCase ⇒ requestSync()
```

---

## 10. Code mẫu 1 chức năng hoàn chỉnh — Feedback (F59)

Mẫu cho cách làm chung của app: **ghi Room trước, backup sau**. Làm đúng thứ tự 1 → 12 (bảng chi tiết ở Mục 14.1) cho mọi chức năng khác.

**1. DTO** — `data/remote/dto/record/FeedbackDto.kt`: phần `data` của loại `feedback` trong push / pull (cùng tên với backend; `uid`, `rowVersion` nằm ở `SyncChangeDto` / `SyncItemDto`, Mục 8.4)

```kotlin
@Serializable
data class FeedbackDto(
    val category: String,             // suggestion | bug | feature | ai_answer
    val content: String,
    val status: String = "new",       // server sở hữu: new | processing | done
    val adminNote: String? = null,    // server sở hữu
    val createdAt: String             // ISO 8601 UTC
)
```

**2. Api** — Feedback **không cần Api riêng**: backup qua `SyncApi.push`, trả lời của Admin về qua `SyncApi.pull` (`entity = feedback`). Cả hai do `ISyncRepository` gọi; phần riêng của Feedback chỉ là `FeedbackSyncHandler`:

```kotlin
// data/remote/api/SyncApi.kt — dùng chung cho mọi loại dữ liệu
interface SyncApi {
    @POST("api/v1/sync/push")
    suspend fun push(@Body body: SyncPushRequestDto): Response<ApiResponse<SyncPushResultDto>>

    @GET("api/v1/sync/pull")
    suspend fun pull(@Query("entity") entity: String, @Query("after") after: Long,
                     @Query("limit") limit: Int = AppConstants.Sync.PULL_LIMIT): Response<ApiResponse<SyncPullResponseDto>>
}

// data/repository/sync/FeedbackSyncHandler.kt — chuyển Room ⇄ DTO cho loại "feedback" (Mục 8.4)
class FeedbackSyncHandler @Inject constructor(private val feedbackDao: FeedbackDao) : ISyncHandler {
    override val entity = AppConstants.SyncEntity.FEEDBACK

    override suspend fun loadChange(uid: String): SyncChangeDto? = feedbackDao.findByUid(uid)?.let {
        SyncChangeDto(entity, it.uid, rowVersion = 1,                       // bảng chỉ thêm (R11)
            data = AppJson.encodeToJsonElement(FeedbackDto(it.category, it.content, it.status, it.adminNote, DateUtils.toIso(it.createdAt))))
    }

    override suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean {
        val dto = AppJson.decodeFromJsonElement<FeedbackDto>(item.data)
        if (feedbackDao.findByUid(item.uid) == null) {                     // máy mới: thêm lại phản hồi cũ
            val createdAt = DateUtils.parseIso(dto.createdAt)
            feedbackDao.insert(FeedbackEntity(uid = item.uid, category = dto.category, content = dto.content,
                status = dto.status, adminNote = dto.adminNote, createdAt = createdAt, updatedAt = createdAt))
        } else {
            feedbackDao.updateServerFields(item.uid, dto.status, dto.adminNote)   // field server sở hữu luôn lấy server
        }
        return true                                                         // feedback không có bảng cha
    }
}
```

**3. Entity + Dao** — `data/local/entity/FeedbackEntity.kt`, `data/local/dao/FeedbackDao.kt` (thêm vào `AppDatabase`)

```kotlin
@Entity(tableName = "feedback", indices = [Index(value = ["uid"], unique = true)])
data class FeedbackEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,
    val uid: String = UUID.randomUUID().toString(),                   // sinh lúc tạo, dùng chung với server (R4)
    val category: String,
    val content: String,
    val status: String = "new",                                       // Admin đổi: processing | done
    @ColumnInfo(name = "admin_note") val adminNote: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

@Dao
interface FeedbackDao {
    @Insert suspend fun insert(feedback: FeedbackEntity): Long

    @Query("SELECT * FROM feedback WHERE uid = :uid")
    suspend fun findByUid(uid: String): FeedbackEntity?

    @Query("UPDATE feedback SET status = :status, admin_note = :adminNote WHERE uid = :uid")
    suspend fun updateServerFields(uid: String, status: String, adminNote: String?)

    @Query("SELECT * FROM feedback ORDER BY created_at DESC")
    fun observeAll(): Flow<List<FeedbackEntity>>
}
```

**4. Interface Repository** — `data/repository/IFeedbackRepository.kt`

```kotlin
interface IFeedbackRepository {
    suspend fun send(category: String, content: String): AppResult<Long>   // trả local_id
    fun observeMine(): Flow<List<FeedbackEntity>>
}
```

**5. RepositoryImpl** — `data/repository/FeedbackRepositoryImpl.kt`

```kotlin
class FeedbackRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val feedbackDao: FeedbackDao,
    private val outboxDao: OutboxDao,
    private val syncScheduler: SyncScheduler
) : IFeedbackRepository {

    override suspend fun send(category: String, content: String): AppResult<Long> {
        val now = System.currentTimeMillis()
        val localId = db.withTransaction {            // dữ liệu + Outbox trong CÙNG 1 transaction (Mục 6.1)
            val feedback = FeedbackEntity(category = category, content = content, createdAt = now, updatedAt = now)
            val id = feedbackDao.insert(feedback)
            outboxDao.enqueue(AppConstants.SyncEntity.FEEDBACK, feedback.uid, version = 1, now = now)
            id
        }
        syncScheduler.enqueue()                       // backup chạy nền, không chờ server
        return AppResult.Success(localId)
    }

    override fun observeMine(): Flow<List<FeedbackEntity>> = feedbackDao.observeAll()
}
```

**6. Đăng ký Hilt** — `di/RepositoryModule.kt` và `di/AppModule.kt`

```kotlin
// RepositoryModule.kt
@Binds abstract fun bindFeedbackRepository(impl: FeedbackRepositoryImpl): IFeedbackRepository

@Binds @IntoSet abstract fun bindFeedbackSyncHandler(impl: FeedbackSyncHandler): ISyncHandler   // dữ liệu có backup

// AppModule.kt
@Provides fun provideFeedbackDao(db: AppDatabase): FeedbackDao = db.feedbackDao()
```

> `UseCase` ở bước 7 không cần khai báo ở `di/`: Hilt tự tạo nhờ `@Inject constructor`.

**7. UseCase** — `usecase/feedback/SendFeedbackUseCase.kt`

```kotlin
class SendFeedbackUseCase @Inject constructor(
    private val feedbackRepository: IFeedbackRepository
) {
    suspend operator fun invoke(category: String, content: String): AppResult<Long> =
        feedbackRepository.send(category, content.trim())      // luật: cắt khoảng trắng trước khi lưu
}
```

**8. ViewModel** — `ui/feedback/FeedbackViewModel.kt`

```kotlin
@HiltViewModel
class FeedbackViewModel @Inject constructor(
    private val sendFeedbackUseCase: SendFeedbackUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<Long>>(UiState.Idle)
    val uiState: StateFlow<UiState<Long>> = _uiState

    private val _message = MutableSharedFlow<String>()
    val message: SharedFlow<String> = _message

    fun send(category: String, content: String) {
        if (content.isBlank()) {
            _uiState.value = UiState.Error("Nội dung không được để trống")
            return
        }
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            when (val result = sendFeedbackUseCase(category, content)) {
                is AppResult.Success -> {
                    _uiState.value = UiState.Success(result.data)
                    _message.emit("Đã ghi nhận phản hồi, cảm ơn bạn!")   // đã lưu máy; gửi lên server khi có mạng
                }
                is AppResult.Error -> _uiState.value = UiState.Error(result.message)
            }
        }
    }
}
```

**9. Layout** — `res/layout/fragment_feedback.xml` (rút gọn)

```xml
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:app="http://schemas.android.com/apk/res-auto"
    android:layout_width="match_parent" android:layout_height="match_parent"
    android:orientation="vertical" android:padding="16dp">

    <com.google.android.material.chip.ChipGroup
        android:id="@+id/chipGroupCategory"
        android:layout_width="match_parent" android:layout_height="wrap_content"
        app:singleSelection="true" app:selectionRequired="true">
        <!-- 4 Chip: chipSuggestion (checked) · chipBug · chipFeature · chipAiAnswer -->
    </com.google.android.material.chip.ChipGroup>

    <com.google.android.material.textfield.TextInputLayout
        android:id="@+id/tilContent"
        android:layout_width="match_parent" android:layout_height="wrap_content"
        android:hint="@string/feedback_content_hint">
        <com.google.android.material.textfield.TextInputEditText
            android:id="@+id/edtContent"
            android:layout_width="match_parent" android:layout_height="wrap_content"
            android:minLines="4" android:maxLength="2000" />
    </com.google.android.material.textfield.TextInputLayout>

    <com.google.android.material.button.MaterialButton
        android:id="@+id/btnSend"
        android:layout_width="match_parent" android:layout_height="wrap_content"
        android:text="@string/feedback_send" />

    <ProgressBar android:id="@+id/progressBar"
        android:layout_width="wrap_content" android:layout_height="wrap_content"
        android:layout_gravity="center" android:visibility="gone" />
</LinearLayout>
```

**10. Fragment** — `ui/feedback/FeedbackFragment.kt`

```kotlin
@AndroidEntryPoint
class FeedbackFragment : Fragment(R.layout.fragment_feedback) {

    private val viewModel: FeedbackViewModel by viewModels()
    private var _binding: FragmentFeedbackBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentFeedbackBinding.bind(view)

        binding.btnSend.setOnClickListener {
            viewModel.send(selectedCategory(), binding.edtContent.text.toString())
        }
        collectWhenStarted(viewModel.uiState) { render(it) }
        collectWhenStarted(viewModel.message) { showToast(it) }
    }

    private fun render(state: UiState<Long>) {
        binding.progressBar.isVisible = state is UiState.Loading
        binding.btnSend.isEnabled = state !is UiState.Loading
        binding.tilContent.error = (state as? UiState.Error)?.message
        if (state is UiState.Success) findNavController().navigateUp()
    }

    private fun selectedCategory(): String = when (binding.chipGroupCategory.checkedChipId) {
        R.id.chipBug -> "bug"
        R.id.chipFeature -> "feature"
        R.id.chipAiAnswer -> "ai_answer"
        else -> "suggestion"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null                     // tránh rò rỉ bộ nhớ
    }
}
```

**11. Điều hướng** — thêm vào `res/navigation/nav_main.xml`

```xml
<fragment
    android:id="@+id/feedbackFragment"
    android:name="com.aistudymentor.ui.feedback.FeedbackFragment"
    android:label="@string/feedback_title" />
```

**12. Test** — `src/test/java/com/aistudymentor/.../FeedbackViewModelTest.kt`

```kotlin
// test/.../FeedbackViewModelTest.kt — UseCase là class thật, chỉ thay Repository bằng Fake (chữ L, D của SOLID)
class FakeFeedbackRepository : IFeedbackRepository {
    override suspend fun send(category: String, content: String) = AppResult.Success(1L)
    override fun observeMine() = flowOf(emptyList<FeedbackEntity>())
}

// val viewModel = FeedbackViewModel(SendFeedbackUseCase(FakeFeedbackRepository()))
```

---

## 11. Code nền tảng dùng chung

### 11.1 `ApiResponse` — khớp định dạng backend `{ success, message, data, errorCode }`

```kotlin
// data/remote/dto/common/ApiResponse.kt
@Serializable
data class ApiResponse<T>(
    val success: Boolean,
    val message: String? = null,
    val data: T? = null,
    val errorCode: String? = null
)
// Phân trang của pull dùng con trỏ (nextAfter, hasMore) trong SyncPullResponseDto — Mục 8.4
```

### 11.2 `AppResult` + `safeApiCall`

```kotlin
// utils/AppResult.kt
sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(val code: String, val message: String, val httpStatus: Int? = null) : AppResult<Nothing>
}
```

```kotlin
// utils/SafeApiCall.kt
suspend fun <T> safeApiCall(call: suspend () -> Response<ApiResponse<T>>): AppResult<T> =
    withContext(Dispatchers.IO) {
        try {
            val response = call()
            val body = response.body()
            if (response.isSuccessful && body?.success == true && body.data != null) {
                AppResult.Success(body.data)
            } else {
                toError(response)
            }
        } catch (e: IOException) {
            AppResult.Error(AppConstants.ErrorCode.NETWORK, "Không có kết nối mạng")
        } catch (e: Exception) {
            AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Có lỗi xảy ra, vui lòng thử lại")
        }
    }

// Cho API không trả data (PUT /me/fcm-token)
suspend fun safeApiCallNoData(call: suspend () -> Response<ApiResponse<JsonElement>>): AppResult<Unit> =
    when (val result = safeApiCall { call() }) {
        is AppResult.Error -> if (result.httpStatus in 200..299) AppResult.Success(Unit) else result
        is AppResult.Success -> AppResult.Success(Unit)
    }

private fun toError(response: Response<*>): AppResult.Error {
    val body = response.errorBody()?.string()?.let {
        runCatching { AppJson.decodeFromString<ApiResponse<JsonElement>>(it) }.getOrNull()
    }
    val code = body?.errorCode ?: when (response.code()) {
        401 -> AppConstants.ErrorCode.UNAUTHORIZED
        in 200..299 -> AppConstants.ErrorCode.NO_DATA
        else -> AppConstants.ErrorCode.UNKNOWN
    }
    val message = body?.message ?: when (response.code()) {
        401 -> "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"
        else -> "Có lỗi xảy ra (mã ${response.code()})"
    }
    return AppResult.Error(code, message, response.code())
}
```

| `errorCode` (từ server, hoặc do `IAiRepository` tạo) | App xử lý |
|---|---|
| `VALIDATION_ERROR` | Hiện `message` dưới ô nhập; với 1 mục push ⇒ dòng Outbox `FAILED` |
| `UNAUTHORIZED` (401) | Về màn đăng nhập, **giữ Room và Outbox** (Mục 8.3) |
| `ACCOUNT_LOCKED` (403) | Báo "Tài khoản đã bị khóa", về màn đăng nhập, giữ Room |
| `FORBIDDEN` (1 mục push) | Bản ghi không thuộc user ⇒ dòng Outbox `FAILED` |
| `PARENT_MISSING` (1 mục push) | Giữ `PENDING`, gửi lại lượt sau |
| `QUOTA_EXCEEDED` | Báo đã dùng hết lượt hôm nay, khóa nút gửi |
| `AI_UNAVAILABLE` | Báo AI đang bận, cho bấm "Thử lại" |
| `NETWORK` (của app) | Lưu chờ đồng bộ nếu chức năng hỗ trợ offline, ngược lại báo mất mạng |

### 11.3 Gắn token — `AuthInterceptor`

```kotlin
class AuthInterceptor @Inject constructor(
    private val supabase: SupabaseClient
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): okhttp3.Response {
        val token = supabase.auth.currentAccessTokenOrNull()      // supabase-kt tự làm mới token trước khi hết hạn
        val request = chain.request().newBuilder().apply {
            if (token != null) header("Authorization", "Bearer $token")
        }.build()
        return chain.proceed(request)
    }
}
```

### 11.4 `AppModule` (rút gọn)

```kotlin
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton
    fun provideSupabase(sessionManager: SecureSessionManager): SupabaseClient =
        createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY) {
            install(Auth) { this.sessionManager = sessionManager }   // lưu session mã hóa (SDD D8)
            install(Storage)                                         // upload ảnh/PDF (StorageClient)
        }

    @Provides @Singleton                              // client gọi SERVER: có gắn token Supabase
    fun provideOkHttp(authInterceptor: AuthInterceptor): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(authInterceptor)
        .apply { if (BuildConfig.DEBUG) addInterceptor(HttpLoggingInterceptor().setLevel(HttpLoggingInterceptor.Level.BODY)) }
        .build()

    @Provides @Singleton @Named("ai")                 // client gọi AI: KHÔNG gắn token Supabase (G2)
    fun provideAiOkHttp(): OkHttpClient = OkHttpClient.Builder()
        .readTimeout(60, TimeUnit.SECONDS)            // AI có thể trả lời chậm
        .build()

    @Provides @Singleton
    fun provideRetrofit(client: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.API_BASE_URL)
        .client(client)
        .addConverterFactory(AppJson.asConverterFactory("application/json".toMediaType()))
        .build()

    // 1 dòng / Api — 4 Api
    @Provides @Singleton fun provideConfigApi(retrofit: Retrofit): ConfigApi = retrofit.create(ConfigApi::class.java)
    @Provides @Singleton fun provideSyncApi(retrofit: Retrofit): SyncApi = retrofit.create(SyncApi::class.java)
    @Provides @Singleton fun provideAccountApi(retrofit: Retrofit): AccountApi = retrofit.create(AccountApi::class.java)
    @Provides @Singleton fun provideLeaderboardApi(retrofit: Retrofit): LeaderboardApi = retrofit.create(LeaderboardApi::class.java)

    // provideDatabase: xem Mục 6.3
    @Provides fun provideConversationDao(db: AppDatabase): ConversationDao = db.conversationDao()
    // … 1 dòng / Dao
}
```

```kotlin
// utils/AppJson.kt
val AppJson = Json {
    ignoreUnknownKeys = true      // backend thêm field mới không làm app lỗi
    explicitNulls = false
    coerceInputValues = true
}
```

> Tên hàm và cách cấu hình `SessionManager` của supabase-kt có thể khác giữa các phiên bản — kiểm tra lại tài liệu supabase-kt đúng version ghim trong `libs.versions.toml`.

### 11.5 `SecureStorage` — mã hóa bằng Android Keystore

```kotlin
@Singleton
class SecureStorage @Inject constructor(@ApplicationContext context: Context) {

    private val prefs = context.getSharedPreferences("secure_prefs", Context.MODE_PRIVATE)

    fun putString(key: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, getOrCreateKey()) }
        val encrypted = cipher.iv + cipher.doFinal(value.toByteArray())
        prefs.edit().putString(key, Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }

    fun getString(key: String): String? {
        val bytes = prefs.getString(key, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, bytes, 0, 12))
        }
        return String(cipher.doFinal(bytes, 12, bytes.size - 12))
    }

    fun remove(key: String) = prefs.edit().remove(key).apply()

    fun getOrCreateDbPassphrase(): ByteArray {
        val saved = getString(KEY_DB_PASSPHRASE)
        if (saved != null) return Base64.decode(saved, Base64.NO_WRAP)
        val random = ByteArray(32).also { SecureRandom().nextBytes(it) }
        putString(KEY_DB_PASSPHRASE, Base64.encodeToString(random, Base64.NO_WRAP))
        return random
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        }.generateKey()
    }

    companion object {
        private const val KEY_ALIAS = "ai_study_mentor_key"
        private const val KEY_DB_PASSPHRASE = "db_passphrase"
        const val KEY_SESSION = "supabase_session"
        const val KEY_PENDING_FCM_TOKEN = "pending_fcm_token"
        const val KEY_OWNER_UID = "owner_uid"                  // user đang sở hữu dữ liệu trong Room (Mục 8.3)
        const val KEY_PULL_CURSOR_PREFIX = "pull_cursor."      // + AppConstants.SyncEntity.*, lưu nextAfter của lần pull trước
        const val KEY_LAST_SYNC_AT = "last_sync_at"            // "Đã đồng bộ lúc …" trên Home
    }
}
```

### 11.6 `collectWhenStarted` — Fragment theo dõi Flow bằng 1 dòng

```kotlin
// utils/Extensions.kt
fun <T> Fragment.collectWhenStarted(flow: Flow<T>, action: suspend (T) -> Unit) {
    viewLifecycleOwner.lifecycleScope.launch {
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            flow.collect { action(it) }
        }
    }
}

fun Fragment.showToast(message: String) = Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
```

### 11.7 `AppConstants` — cùng giá trị với backend

```kotlin
object AppConstants {
    object GameMode     { const val STANDARD = "STANDARD"; const val EXAM = "EXAM"; const val PRACTICE = "PRACTICE" }
    object Difficulty   { const val EASY = "EASY"; const val MEDIUM = "MEDIUM"; const val HARD = "HARD"; const val MIXED = "MIXED" }
    object QuestionType { const val MULTIPLE_CHOICE = "MULTIPLE_CHOICE"; const val FILL_BLANK = "FILL_BLANK"; const val SHORT_ANSWER = "SHORT_ANSWER" }
    object SyncState    { const val PENDING = "PENDING"; const val SYNCING = "SYNCING"; const val FAILED = "FAILED" }   // gửi xong ⇒ xóa dòng Outbox
    object RequestState { const val RECEIVED = "RECEIVED"; const val PROCESSING = "PROCESSING"; const val COMPLETED = "COMPLETED"; const val FAILED = "FAILED" }
    object SyncEntity   { const val PROFILE = "profile"; const val CONVERSATION = "conversation"; const val MESSAGE = "message"; const val GAME = "game"
                          const val ATTEMPT = "attempt"; const val XP = "xp"; const val AI_USAGE = "ai_usage"; const val USER_REWARD = "user_reward"
                          const val NOTIFICATION = "notification"; const val FEEDBACK = "feedback"
                          val ORDER = listOf(PROFILE, CONVERSATION, MESSAGE, GAME, ATTEMPT, XP, AI_USAGE, USER_REWARD, NOTIFICATION, FEEDBACK) }  // cha trước con
    object PushStatus   { const val APPLIED = "APPLIED"; const val IGNORED = "IGNORED"; const val RETRY = "RETRY"; const val REJECTED = "REJECTED" }
    object ErrorCode {
        const val VALIDATION = "VALIDATION_ERROR"; const val UNAUTHORIZED = "UNAUTHORIZED"; const val FORBIDDEN = "FORBIDDEN"
        const val ACCOUNT_LOCKED = "ACCOUNT_LOCKED"; const val PARENT_MISSING = "PARENT_MISSING"
        const val QUOTA_EXCEEDED = "QUOTA_EXCEEDED"; const val AI_UNAVAILABLE = "AI_UNAVAILABLE"
        const val NETWORK = "NETWORK"; const val NO_DATA = "NO_DATA"; const val UNKNOWN = "UNKNOWN"
    }
    object Upload { const val MAX_BYTES = 5L * 1024 * 1024; val ALLOWED_MIME = listOf("image/jpeg", "image/png", "application/pdf") }
    object AiFeature { const val CHAT = "chat"; const val IMAGE_EXTRACT = "image_extract"; const val ENHANCE = "enhance"
                       const val GAME = "game"; const val PRACTICE = "practice"; const val INSIGHT = "insight" }
    object Xp       { const val CHAT = 5; const val PRACTICE_PER_CORRECT = 5; const val REVIEW = 2; const val RETAKE = 2 }
    object Defaults { const val CHAT_PER_DAY = 30; const val GAME_PER_DAY = 10; const val MAX_QUESTIONS = 20 }   // dùng khi chưa tải được cấu hình
    object Sync     { const val MAX_RETRY = 5; const val PUSH_BATCH = 100; const val PULL_LIMIT = 200 }
    object NavArgs { const val CONVERSATION_LOCAL_ID = "conversationLocalId"; const val GAME_ID = "gameId"; const val QUIZ_ID = "quizId"; const val ATTEMPT_LOCAL_ID = "attemptLocalId" }
}
```

---

## 12. Quy tắc đặt tên

| Thành phần | Quy tắc | Ví dụ |
|---|---|---|
| Package | chữ thường, không gạch dưới | `ui.gamification` |
| Class / file | `PascalCase`, 1 class chính / 1 file | `QuizPlayViewModel.kt` |
| Fragment / ViewModel | `<Màn hình>Fragment` + `<Màn hình>ViewModel` cùng package | `QuizPlayFragment`, `QuizPlayViewModel` |
| Dialog / Adapter | `<Tên>Dialog`, `<Đối tượng>Adapter` | `CreateGameDialog`, `MessageAdapter` |
| **Interface Repository** | **Bắt buộc tiền tố `I`** + `PascalCase`: `I<Nhóm>Repository` — giống quy ước C# `IChatService` ở backend. **Chỉ áp dụng cho Repository**; Api (Retrofit) và Dao (Room) là interface do framework sinh code nên giữ tên thường | `IChatRepository` |
| Repository | Interface `I<Nhóm>Repository` + lớp hiện thực `<Nhóm>RepositoryImpl` (file đặt tên theo tên class) | `IChatRepository` / `ChatRepositoryImpl` |
| UseCase | `<Động từ><Đối tượng>UseCase` — **class cụ thể, không có interface, không tiền tố `I`**; 1 hàm `operator fun invoke`; file trong `usecase/<nhóm>/` | `AskQuestionUseCase`, `SubmitQuizUseCase` |
| Api (Retrofit) | `<Việc>Api` trong `data/remote/api/`; **không** tiền tố `I` — khớp `<Việc>ApiController` của backend | `SyncApi` ⇄ `SyncApiController` |
| Sync handler | `<Loại>SyncHandler : ISyncHandler` trong `data/repository/sync/` — cùng tên với handler ở server | `FeedbackSyncHandler` |
| Integration | `<Tên>Provider`, `<Tên>Client`, `AiGateway` trong `integration/<dịch vụ>/`; riêng interface nhà cung cấp AI có tiền tố `I` (nhóm tự viết, có nhiều lớp hiện thực — giống server) | `IAiProvider`, `GeminiProvider`, `StorageClient` |
| DTO | **Giống hệt backend**: `<Hành động><Đối tượng>RequestDto`, `<Đối tượng>Dto` | `CreateGameRequestDto`, `GameBundleDto` |
| Entity / Dao | Entity: `<Đối tượng>Entity` · Dao: `<Nhóm>Dao` (không có `I`) | `MessageEntity`, `ConversationDao` |
| Lớp Fake (test) | `Fake<TênInterfaceBỏI>` | `FakeFeedbackRepository : IFeedbackRepository` |
| Không thêm `I` | UseCase, Api (Retrofit), Dao (Room), `sealed interface` dùng làm kiểu dữ liệu/trạng thái (`UiState`, `AppResult`) và interface của thư viện (`Interceptor`, `Flow`, …) | `SyncApi`, `ConversationDao`, `UiState<T>`, `AppResult<T>` |
| Hàm Repository | động từ rõ nghĩa; `observeX()` trả `Flow` (Room), còn lại là `suspend` | `observeMessages()`, `sendMessage()`, `pushOutbox()` |
| Biến | `camelCase`; private `MutableStateFlow` có tiền tố `_` | `_uiState` / `uiState` |
| Hằng số | `UPPER_SNAKE_CASE` trong `AppConstants` | `AppConstants.SyncState.PENDING` |
| Layout | `activity_`, `fragment_`, `item_`, `dialog_`, `view_` + tên màn hình | `fragment_quiz_play.xml`, `item_message_ai.xml` |
| View ID | `camelCase`, tiền tố theo loại view | `btnSend`, `edtContent`, `tilContent`, `rvMessages`, `tvTitle`, `imgAvatar` |
| String | `<nhóm>_<mô tả>` | `chat_pending_send`, `game_create_title` |
| Destination trong nav | `<tên>Fragment` viết thường chữ đầu | `@+id/quizPlayFragment` |

---

## 13. Thư viện

> Ghim phiên bản trong `gradle/libs.versions.toml`, dùng bản **stable mới nhất tại ngày tạo dự án**.

| Nhóm | Thư viện | Dùng cho |
|---|---|---|
| Nền tảng | `androidx.core:core-ktx` · `androidx.appcompat:appcompat` · `com.google.android.material:material` · `androidx.constraintlayout:constraintlayout` | Activity, Material 3, layout |
| Fragment & Lifecycle | `androidx.fragment:fragment-ktx` · `androidx.lifecycle:lifecycle-viewmodel-ktx` · `lifecycle-runtime-ktx` · `androidx.core:core-splashscreen` | `by viewModels()`, `viewModelScope`, `repeatOnLifecycle`, splash |
| Điều hướng | `androidx.navigation:navigation-fragment-ktx` · `navigation-ui-ktx` | `nav_main.xml`, BottomNav |
| Bất đồng bộ | `org.jetbrains.kotlinx:kotlinx-coroutines-android` | `suspend`, `Flow`, `StateFlow` |
| DI | `com.google.dagger:hilt-android` + `hilt-compiler` (KSP) · `androidx.hilt:hilt-work` + `androidx.hilt:hilt-compiler` | Tiêm UseCase vào ViewModel, Repository vào UseCase, Repository vào Worker |
| Mạng | `com.squareup.retrofit2:retrofit` · `converter-kotlinx-serialization` · `com.squareup.okhttp3:okhttp` · `logging-interceptor` · `org.jetbrains.kotlinx:kotlinx-serialization-json` | Gọi server `/api/v1/*` và REST của Gemini / OpenAI |
| Auth & Storage | `io.github.jan-tennert.supabase:auth-kt` · `storage-kt` (+ BOM) · `io.ktor:ktor-client-okhttp` | F01, F02, F43 · upload ảnh/PDF (F07) |
| Lưu cục bộ | `androidx.room:room-runtime` · `room-ktx` · `room-compiler` (KSP) · `net.zetetic:sqlcipher-android` · `androidx.sqlite:sqlite-ktx` | Cache, dữ liệu chờ đồng bộ, mã hóa |
| Đồng bộ nền | `androidx.work:work-runtime-ktx` | `SyncWorker` |
| Push | `com.google.firebase:firebase-bom` · `firebase-messaging` | F38–F41, F60 |
| Ảnh | `io.coil-kt.coil3:coil` · `coil-network-okhttp` | Ảnh bài tập, avatar |
| Nội dung AI | `io.noties.markwon:core` · `ext-latex` · `ext-tables` | Hiển thị Markdown + công thức toán trong câu trả lời |
| Biểu đồ | `com.github.PhilJay:MPAndroidChart` (JitPack) | F28–F31 |
| Test | `junit:junit` · `org.jetbrains.kotlinx:kotlinx-coroutines-test` · `io.mockk:mockk` | Test `QuizGrader`, `PasswordValidator`, ViewModel |

**Plugin:** `com.android.application` · `org.jetbrains.kotlin.android` · `org.jetbrains.kotlin.plugin.serialization` · `com.google.devtools.ksp` · `com.google.dagger.hilt.android` · `com.google.gms.google-services`.

**Cấu hình thêm bắt buộc:**
- `buildFeatures { viewBinding = true; buildConfig = true }`.
- Đọc `API_BASE_URL`, `SUPABASE_URL`, `SUPABASE_ANON_KEY` từ `local.properties` vào `buildConfigField`. Bản **debug** đọc thêm `GEMINI_API_KEY`, `OPENAI_API_KEY` (tùy chọn) để chạy khi chưa có server; bản release **không** chứa khóa AI.
- `AiStudyMentorApp` implement `Configuration.Provider` (dùng `HiltWorkerFactory`) và tắt `WorkManagerInitializer` mặc định trong `AndroidManifest.xml`.
- `android:allowBackup="false"` + `data_extraction_rules.xml` để không sao lưu DB/session.
- Bản release bật R8 (`isMinifyEnabled = true`).

| Build | `API_BASE_URL` | Ghi chú |
|---|---|---|
| `debug` | `http://10.0.2.2:<port>/` (emulator gọi backend chạy trên máy) | Cho phép cleartext **chỉ** với `10.0.2.2` qua `src/debug/res/xml/network_security_config.xml`; bật log OkHttp |
| `release` | URL HTTPS của backend | Chỉ HTTPS, R8, ký bằng keystore release (không commit) |

---

## 14. Lộ trình triển khai

### 14.1 Công thức 12 bước cho mọi chức năng (theo Mục 10)

**Sơ đồ tổng quan.** Số trong `[ ]` là **thứ tự lập trình viên code** (từ tầng dưới lên); khi app chạy thì luồng đi ngược lại, từ UI xuống Data.

```
┌─ TẦNG UI (ui/) ──────────────────────────────────────────────────────────┐
│ [9] Layout XML      [10] Fragment      [11] nav_main.xml                 │
│ [8] ViewModel — giữ uiState / message, chỉ gọi UseCase                   │
└────────────────────────────────────┬─────────────────────────────────────┘
                                     ▼ gọi
┌─ TẦNG USECASE (usecase/) ────────────────────────────────────────────────┐
│ [7] <Động từ><Đối tượng>UseCase — luật nghiệp vụ, không có interface     │
└────────────────────────────────────┬─────────────────────────────────────┘
                                     ▼ gọi qua interface
┌─ TẦNG DATA (data/) ──────────────────────────────────────────────────────┐
│ [4] I<Nhóm>Repository  ◄── [6] Hilt @Binds ──  [5] <Nhóm>RepositoryImpl  │
│                                                            │             │
│              ┌───────────────────────────────────┬─────────┘             │
│              ▼                                   ▼                       │
│   [2] Api server (tùy chọn) + [1] DTO    [3] Entity + Dao                │
│              │                                   │                       │
│              ▼                                   ▼                       │
│   Server: backup · cấu hình              Room (SQLCipher) — ghi trước    │
└──────────────────────────────────────────────────────────────────────────┘
 [12] Test: Fake<Nhóm>Repository thay [4] để test [7] và [8] không cần mạng
```

**Bảng chi tiết** (làm lần lượt từ bước 1 đến 12):

| Bước | Ghi chú (mục đích) | Khai báo / viết gì | Vị trí file | Lưu ý |
|---|---|---|---|---|
| **1. DTO** | Định nghĩa phần `data` khi backup / tải về | `@Serializable data class <Đối tượng>Dto` | `data/remote/dto/record/` | Tên và field giống hệt DTO server (camelCase); thời gian là `String` ISO 8601; `uid`, `rowVersion` nằm ở khung `SyncChangeDto` |
| **2. Api (Retrofit)** *(hầu như không cần)* | Chỉ khi cần đọc online mà không lưu Room (như `LeaderboardApi`) | `interface <Việc>Api` + `suspend fun`, trả `Response<ApiResponse<T>>` | `data/remote/api/` | Backup / khôi phục đi chung `SyncApi`, gọi AI qua `IAiRepository` ⇒ **không** thêm Api; không có logic; **không** tiền tố `I` |
| **3. Entity + Dao** *(tùy chọn)* | Lưu dữ liệu cục bộ để xem/làm bài offline | `@Entity data class <Đối tượng>Entity` · `@Dao interface <Nhóm>Dao` (`@Query` trả `Flow<T>`, `findByUid`) · thêm vào `@Database` · dữ liệu cần backup: thêm `<Loại>SyncHandler` (Mục 8.4) | `data/local/entity/`, `data/local/dao/`, `AppDatabase.kt`, `data/repository/sync/` | Bỏ qua nếu chức năng chỉ online; thêm entity phải tăng `version`; bảng app tạo có `localId` + `uid` (+ `rowVersion` nếu sửa được — Mục 6) |
| **4. Khai báo interface Repository** | Chốt "hợp đồng" dữ liệu mà UseCase sẽ gọi — chưa có code xử lý | `interface I<Nhóm>Repository`: chỉ chữ ký hàm — `suspend fun …: AppResult<T>`, hàm đọc Room trả `Flow<T>` | `data/repository/I<Nhóm>Repository.kt` | **Có** tiền tố `I`; chốt tên hàm ở đây rồi UseCase mới code được |
| **5. Hiện thực Repository (Impl)** | Ghi/đọc Room, ghi Outbox, hẹn đồng bộ | `class <Nhóm>RepositoryImpl @Inject constructor(dao, outboxDao, syncScheduler…) : I<Nhóm>Repository` | `data/repository/<Nhóm>RepositoryImpl.kt` | Chỉ lớp này được dùng Api/Dao/`integration`/`SyncScheduler`; **ghi Room trước** rồi UI đọc Room; dữ liệu cần backup ⇒ `outboxDao.enqueue(entity, uid, rowVersion)` cùng transaction + `SyncScheduler.enqueue()` |
| **6. Đăng ký Hilt** | Cho Hilt biết nối interface với Impl và cách tạo Api/Dao | `@Binds abstract fun bind<Nhóm>Repository(impl: <Nhóm>RepositoryImpl): I<Nhóm>Repository` · `@Provides fun provide<Nhóm>Api(retrofit): <Nhóm>Api` · `@Provides fun provide<Nhóm>Dao(db)` (nếu có) | `di/RepositoryModule.kt`, `di/AppModule.kt` | Mỗi loại 1 dòng; thiếu thì build lỗi "cannot be provided"; chỉ thêm dòng, không sắp xếp lại khối của người khác |
| **7. UseCase** | Chứa **logic nghiệp vụ** của chức năng | `class <Động từ><Đối tượng>UseCase @Inject constructor(private val repository: I<Nhóm>Repository)` + `suspend operator fun invoke(…)` | `usecase/<nhóm>/` | Kiểm tra điều kiện, tính toán, phối hợp nhiều Repository; không interface; **không** khai báo ở `di/` |
| **8. ViewModel** | Giữ trạng thái màn hình, nhận thao tác từ UI | `@HiltViewModel class <Màn hình>ViewModel @Inject constructor(useCase…)` · `uiState: StateFlow<UiState<T>>` · `message: SharedFlow<String>` | `ui/<nhóm>/` | Chỉ gọi UseCase; kiểm tra dữ liệu nhập; xử lý `AppResult.Success/Error`; không giữ View/Context |
| **9. Layout XML** | Vẽ giao diện màn hình | `fragment_<màn>.xml` (+ `item_*`, `dialog_*`); id `camelCase` có tiền tố loại view (`btnSend`, `tilContent`) | `res/layout/` | Có đủ trạng thái Loading/Empty/Error (`view_state_*`); chữ đưa vào `strings.xml` |
| **10. Fragment** | Gắn giao diện với ViewModel | `@AndroidEntryPoint class <Màn hình>Fragment : Fragment(R.layout.…)` + ViewBinding · `collectWhenStarted(viewModel.uiState) { render(it) }` | `ui/<nhóm>/` | Chỉ hiển thị và điều hướng, không logic; `_binding = null` ở `onDestroyView` |
| **11. Điều hướng** | Cho phép mở được màn hình | `<fragment android:id="@+id/<màn>Fragment" android:name="com.aistudymentor.ui.<nhóm>.<Màn hình>Fragment" />` + action | `res/navigation/nav_main.xml` | Tham số truyền bằng `bundleOf`, key đặt trong `AppConstants.NavArgs`; là tab thì thêm vào `bottom_nav_menu.xml` |
| **12. Test** | Kiểm tra logic mà không cần mạng/DB | `Fake<Nhóm>Repository : I<Nhóm>Repository` · test UseCase · test ViewModel với UseCase thật + Fake | `src/test/java/com/aistudymentor/` | Cùng nhóm test với `FakeFeedbackRepository` ở Mục 10 |

> `[2]` chỉ làm khi cần đọc online mà không lưu Room; Feedback không cần Api riêng (backup / tải về đi chung `SyncApi`, chỉ thêm `FeedbackSyncHandler`). UseCase (bước 7) được tạo sau Hilt và trước ViewModel; danh sách UseCase của từng nhóm xem Mục 5.2.

### 14.2 Thứ tự làm (app chạy được trước, server làm sau)

| Giai đoạn | Việc | Cần server đã có | Kết quả kiểm tra được |
|---|---|---|---|
| **0. Khung** | Tạo project · Version Catalog · plugin · `AiStudyMentorApp`, `MainActivity`, `nav_main.xml`, BottomNav · theme Material 3 · layout trạng thái loading/empty/error | — | App chạy, chuyển được 5 tab trống |
| **1. Nền tảng** | `utils/` (AppResult, safeApiCall, UiState, AppJson, AppConstants, Extensions, SecureStorage, LevelCalculator) · `ApiResponse` · `AppModule`, `RepositoryModule` · `AuthInterceptor` · Room + SQLCipher (có `app_settings`, `outbox`) · `IConfigRepository` trả giá trị mặc định | — | Build thành công, DB mở được |
| **2. Đăng nhập** | `SecureSessionManager` · `IAuthRepository` · Login, Register (+ `PasswordValidator`), ForgotPassword · `MainViewModel` chọn màn đầu | Supabase Auth + trigger tạo `users` | Đăng ký ⇒ có dòng `users` trên Supabase; đăng nhập vào Home |
| **3. Chức năng mẫu** | **Feedback** đúng Mục 10 | **Không cần** (Admin thấy sau khi có đồng bộ) | Gửi phản hồi cả khi tắt mạng; Room có dòng `feedback` và dòng `outbox` `PENDING` |
| **4. Hồ sơ** | `IAccountRepository` · ProfileSetup, Profile · đăng xuất · 2FA (MfaVerify) | `GET /config`, `GET /sync/pull?entity=profile` | Lần đầu đăng nhập vào màn chọn cấp học/môn/phong cách |
| **5. Hỏi AI** | `integration/ai/` · `IAiRepository` + `ai_usage_logs` · Entity/Dao hội thoại + summary · `IChatRepository` · `ChatFragment` + `MessageAdapter` (user/AI/đang chờ) · đính kèm ảnh · popup trùng · `addXp` bản tối thiểu | **Không cần** (khóa AI debug trong `local.properties`) | Hỏi text/ảnh có câu trả lời; mất mạng thì tin nhắn hiện "Sẽ gửi khi có mạng"; vượt quota thì báo lỗi |
| **6. Lịch sử** | `IHistoryRepository` · History, Bookmark | **Không cần** | Tìm kiếm, lọc môn, bookmark chạy cả khi tắt mạng |
| **7. Game** | Entity/Dao game, attempt · `IGameRepository` · `QuizGrader` (+ unit test) · GameList, CreateGameDialog, StageList, QuizPlay, QuizResult · PracticeSetupDialog trong Chat | **Không cần** | Tạo game 3 màn; làm bài offline được, có phản hồi đúng/sai ngay, có XP |
| **8. Đồng bộ** | `ISyncRepository` (cấu hình, push, pull, đăng nhập / đăng xuất Mục 8.3) · 10 `SyncHandler` · `StorageClient` · `SyncWorker` · `SyncScheduler` · `SyncAllUseCase`, `GetSyncStatusUseCase` | `GET /config`, `POST /sync/push`, `GET /sync/pull` | Đăng nhập máy khác thấy lại dữ liệu; tắt mạng giữa lúc gửi rồi bật lại ⇒ server không bị trùng; Admin đổi quota ⇒ app áp dụng |
| **9. Tiến độ & Gamification** | `IProgressRepository`, `IGamificationRepository` (`xp_ledger`, `level_rewards`, `user_level_rewards`) · Progress (MPAndroidChart), Reward, Leaderboard, Home | `GET /leaderboard` (danh mục reward đi kèm `GET /config`) | Biểu đồ đúng số liệu; nhận được reward khi lên cấp |
| **10. Thông báo** | Firebase · `AppFirebaseMessagingService`, `NotificationHelper` · `INotificationRepository` · NotificationFragment | Pull `notification` + Hangfire + FCM | Admin gửi thông báo ⇒ máy nhận push, bấm vào mở hộp thư |

> Cột "Cần server đã có" là cho bản hoàn chỉnh. Khi **chưa có server**, cách xử lý tạm từng chỗ (hồ sơ tự tạo ở máy, reward mẫu, ẩn các lối vào cần server…) ghi ở Mục 4 của `09_Phan_Cong_Android.md`.

### 14.3 Chia việc

Giai đoạn 1 chỉ làm app (chưa cần server), chia 4 người — chi tiết ở `09_Phan_Cong_Android.md`:

| Người | Android |
|---|---|
| A | Khung, nền tảng, `auth/`, `profile/`, `feedback/` (chức năng mẫu) |
| B | `integration/ai/`, `IAiRepository`, `chat/` |
| C | `game/` |
| D | `gamification/`, `history/`, `progress/`, `home/` |

> Phần đồng bộ, `notification/` và backend chia sau, khi sửa `05`.

> File dùng chung dễ xung đột khi merge: `AppModule.kt`, `RepositoryModule.kt`, `AppDatabase.kt`, `nav_main.xml`, `strings.xml`, `AppConstants.kt` ⇒ mỗi người chỉ **thêm dòng** vào khối của nhóm mình, không sắp xếp lại khối của người khác. Thay đổi `AppDatabase` (thêm entity/cột) phải tăng `version`; giai đoạn phát triển dùng `fallbackToDestructiveMigration()`, trước khi phát hành viết Migration thật.

---

## 15. Việc tiếp theo và điểm cần chốt

Đã sửa theo kiến trúc này: `06` (app), `05` (server), `09` (phân công), `00` (tổng quan), `ERD_UML/class_diagram_2_drawio.mmd`. Các tài liệu sau còn mô tả cơ chế cũ, cần sửa theo:

| Tài liệu | Cần sửa |
|---|---|
| `00_System_Overview.md` | Sơ đồ và bảng điểm nối: thêm App → Gemini/OpenAI, App → Storage; (A) chỉ còn cấu hình + backup; bỏ câu "Android không bao giờ gọi thẳng AI"; luồng 7.1, 7.2, 7.4 |
| `07_De_Xuat_Bang_Room_Android.md` | 17 bảng theo Mục 6 (16 bảng server + `outbox`): R3/R4/R11 mới, `uid` thay `server_id`, `row_version`, Outbox mới (`entity`, `entity_uid`, `queued_version`), 7 bảng mới |
| `ERD_UML/` (ngoài `class_diagram_2_drawio.mmd` đã sửa) | `class_diagram_2.puml`, `class_diagram_2_mermaid.md` chép lại theo bản `.mmd`; `00_README.md` (luật 6, 9); sequence / activity 04, 05, 06, 08, 10–12 còn vẽ server gọi AI, chấm lại, `POST /sync` cũ |
| `base/AI_Study_Mentor_SDD.md` + `ERD_UML/` | Ghi quyết định mới (đề xuất mã **OD-18**) thay cho "không lưu secret AI trên client", "mọi lệnh AI qua AI Gateway của backend" và "server chấm xác minh" (OD-14); sửa Mục 2.1, 3.1–3.6 và sơ đồ 04, 05, 06, 08, 10–12. `ERD_UML/01_erd.puml`: bảng đồng bộ thêm `uid`, `row_version`, `sync_seq`, `is_deleted`; bỏ `sync_requests`, thêm `sync_logs` |

| # | Điểm cần chốt | Đề xuất |
|---|---|---|
| 1 | Khóa AI để ở đâu? | Trong `app_settings`, app lấy qua `GET /config` sau khi đăng nhập (bản này đang theo hướng đó). Sau MVP có thể xem xét Firebase AI Logic + App Check để không cần khóa trong app |
| 2 | Quota và XP do app tính, có thể bị can thiệp | Chấp nhận ở MVP; server dựa vào `ai_usage_logs`, `xp_ledger` đã backup để Admin theo dõi và khóa tài khoản |
| 3 | Nhắc ôn, tổng kết (F38–F41) do ai tạo? | Giữ Hangfire trên server (tính từ dữ liệu backup, gửi FCM) ⇒ app không đổi. Phương án khác: WorkManager tự tạo thông báo từ Room |
| 4 | Reward có số lượng giới hạn (`quantity_remaining`)? | Bỏ giới hạn số lượng; nếu cần giữ thì riêng thao tác nhận thưởng phải gọi server |
| 5 | Dùng 2 máy cùng lúc | `rowVersion` lớn hơn thắng; pull ghi đè bản máy khi không còn dòng Outbox ⇒ 2 máy luôn về cùng dữ liệu (Mục 6.4). Hai máy sửa **cùng 1 field** khi offline thì máy gửi sau mất thay đổi đó — chấp nhận ở MVP (`05`, Mục 10) |
| 6 | Server chặn ghi trùng khi backup bằng cách nào? | **Đã chốt (v3):** theo `uid` + `rowVersion`, bỏ bảng `sync_requests` (`05`, Mục 5.1, 10). Server có thêm `sync_logs` chỉ để Admin xem lịch sử push, app không đổi. Room vẫn 17 bảng |
| 7 | Tài khoản bị khóa vẫn gọi được AI cho tới lần đồng bộ kế | Chấp nhận: `GET /config` chạy đầu mỗi lượt đồng bộ (mở app, có Outbox mới), trả 403 ⇒ về màn đăng nhập |
