# AI Study Mentor — App Android

App cho Student. Kiến trúc MVVM, **ghi Room trước, đồng bộ sau**. Tài liệu gốc:
`../document/project_structure/06_Cau_Truc_Android_MVVM.md` (kiến trúc) · `09_Phan_Cong_Android.md` (phân công).

## 1. Chạy app

1. Mở **thư mục `App_Ai_Study_Mentor/`** bằng Android Studio (không mở thư mục gốc của repo).
2. Chép `local.properties.example` thành `local.properties` rồi điền khóa (xin Hieu qua kênh riêng — **không commit**).
3. Gradle Sync ⇒ chọn emulator ⇒ Run. Bản debug mở **thẳng Home** (đăng nhập giả) và Room đã có **dữ liệu mẫu** để thử chức năng.
4. Đã cài bản cũ trên emulator ⇒ **xóa dữ liệu app 1 lần** (Settings ⇒ Apps ⇒ AI Study Mentor ⇒ Clear storage) để nạp lại dữ liệu mẫu.

| Khóa trong `local.properties` | Dùng cho | Bắt buộc? |
|---|---|---|
| `sdk.dir` | Android SDK (Android Studio tự điền) | Có (không có file `local.properties` vẫn chạy được bản debug với dữ liệu giả) |
| `SUPABASE_URL`, `SUPABASE_ANON_KEY` | Đăng ký / đăng nhập | Khi làm / chạy Auth |
| `GOOGLE_WEB_CLIENT_ID` | Đăng nhập Google (Client ID loại "Web application" trên Google Cloud) | Khi chạy đăng nhập Google |
| `GEMINI_API_KEY`, `OPENAI_API_KEY` | Gọi AI ở bản debug | Khi làm / chạy AI |
| `USE_FAKE_DATA` | Chỉ bản debug. `true` (mặc định): đăng nhập giả + dữ liệu mẫu đủ các bảng. `false`: đăng nhập Supabase thật. Đổi giá trị ⇒ xóa dữ liệu app | Không |
| `API_BASE_URL` | Server (`PUT /me/fcm-token` sau khi đăng nhập; mặc định `http://10.0.2.2:5231/`) | Không |

## 2. Cấu trúc package (`com.aistudymentor`)

| Package | Chứa | Được gọi |
|---|---|---|
| `ui/<nhóm>` | Fragment + ViewModel (+ Adapter, Dialog) | ViewModel chỉ gọi **UseCase** |
| `usecase/<nhóm>` | 1 class = 1 nghiệp vụ (`operator fun invoke`) | Chỉ Repository (interface) + hàm thuần `utils/` |
| `data/repository` | `I<Nhóm>Repository` + `<Nhóm>RepositoryImpl` | Dao, `SyncScheduler`, `integration/` |
| `data/local` | `AppDatabase`, `entity/`, `dao/` | Chỉ Repository |
| `data/remote` | `dto/`, `api/` (giai đoạn sau), `integration/` (AI, Storage, FCM) | Chỉ Repository |
| `sync` · `di` · `utils` · `notification` | Đồng bộ nền · Hilt · dùng chung · thông báo | — |

### Code thật và dữ liệu giả

- **Mọi code trong `src/main` là code thật** của dự án (bảng, Dao, Repository, UseCase, màn hình, đăng nhập Supabase).
  Khi có server / Supabase thật **không phải đổi tên hàm hay thư mục**.
- **Dữ liệu giả CHỈ nằm ở `src/debug/java/com/aistudymentor/fakedata/`** (bản release không có):
  `FakeDataSeeder` bơm dữ liệu mẫu vào Room qua Dao thật · `FakeLoginAuthRepository` đăng nhập luôn thành công.
- Chọn thật / giả bằng `USE_FAKE_DATA` — `main/.../di/AuthModule.kt` chọn; bản release không có `fakedata/` nên luôn thật.

7 luật bắt buộc A1–A7: `06`, Mục 2.2.

## 3. Nền tảng có sẵn (Hieu)

| Thứ | Ở đâu | Dùng thế nào |
|---|---|---|
| DB mã hóa SQLCipher | `data/local/AppDatabase.kt` | Thêm entity vào **khối của mình**, tăng `version`, thêm `provide…Dao` ở `di/AppModule.kt` |
| Hàng chờ backup | `OutboxDao.enqueue(entity, uid, version)` | Gọi **trong** `db.withTransaction { }` cùng lúc ghi dữ liệu, rồi `syncScheduler.enqueue()` |
| Đăng nhập | `IAuthRepository`, `ObserveSessionUseCase` | Phiên đăng nhập; user hiện tại = `AuthState.LoggedIn.userUid` |
| Hồ sơ `users` | `ProfileDao`, `IAccountRepository`, `GetProfileUseCase` | B đọc cấp học / phong cách; D thêm hàm XP vào khối D của `ProfileDao` |
| Cấu hình | `IConfigRepository` + `AppConstants.ConfigKey` | `configRepository.getInt(ConfigKey.GAME_MAX_QUESTIONS)` — chưa có server ⇒ trả mặc định |
| Thời gian | `utils/DateUtils` | `toIso`, `parseIso`, `formatVn`, `startOfTodayMillis`, `toVnDate` |
| Mạng | `utils/NetworkMonitor` | `isOnlineNow()`, `isOnline: Flow<Boolean>` |
| Trạng thái màn hình | `UiState` + `renderState(...)` (`utils/Extensions.kt`) + `view_state_loading/empty/error.xml` | Xem KDoc của `renderState` |
| Mã hóa chuỗi | `utils/SecureStorage` | Lưu session, token… |

## 4. Làm 1 chức năng mới — chép theo Feedback

Mẫu đủ 12 bước (`06`, Mục 10 và 14.1):

| Bước | File mẫu |
|---|---|
| DTO | `data/remote/dto/record/FeedbackDto.kt` |
| Entity + Dao | `data/local/entity/FeedbackEntity.kt` · `data/local/dao/FeedbackDao.kt` |
| Interface + Impl | `data/repository/IFeedbackRepository.kt` · `FeedbackRepositoryImpl.kt` |
| Hilt | `di/RepositoryModule.kt` · `di/AppModule.kt` |
| UseCase | `usecase/feedback/SendFeedbackUseCase.kt` |
| ViewModel · Fragment · Layout | `ui/feedback/` · `res/layout/fragment_feedback.xml` |
| Điều hướng | `res/navigation/nav_main.xml` |

### 4.1 Checklist bảng Room đúng chuẩn đồng bộ (BẮT BUỘC)

Làm đúng ngay từ đầu thì khi có server **chỉ cần viết SyncHandler**, không phải sửa bảng / viết Migration.
Cột và index chi tiết từng bảng: `06`, Mục 6.1.

**Room đã có ĐỦ 17 bảng** (Hieu tạo sẵn, đúng `06` Mục 6.1). B, C, D **không tạo bảng mới** — chỉ THÊM hàm truy vấn
vào khối của mình trong Dao. Cần thêm / sửa cột ⇒ báo Hieu (để tăng `version` một chỗ, tránh xung đột).

| Người | Bảng (Entity) | Dao của mình |
|---|---|---|
| Hieu | `users` · `app_settings` · `outbox` · `feedback` | `ProfileDao` · `ConfigDao` · `OutboxDao` · `FeedbackDao` |
| B | `conversations` · `messages` · `conversation_summary` · `ai_usage_logs` | `ConversationDao` · `AiUsageDao` |
| C | `games` · `quizzes` · `questions` · `quiz_attempts` · `quiz_answers` | `GameDao` · `AttemptDao` |
| D | `xp_ledger` · `level_rewards` (D nạp reward mẫu) · `user_level_rewards` | `GamificationDao` (+ khối D trong `ProfileDao`, `ConversationDao`, `GameDao`, `AttemptDao`) |
| Sau | `notifications` | `NotificationDao` |

Quy tắc dưới đây vẫn phải giữ khi **ghi dữ liệu** vào các bảng:

- [ ] Tên bảng = tên bảng server; tên cột = tên cột ERD, `snake_case` qua `@ColumnInfo` (R2).
- [ ] Bảng app tự tạo: `local_id` tự tăng (PK) + `uid` = `UUID.randomUUID()` lúc tạo, `Index(["uid"], unique = true)` (R4).
- [ ] Bảng sửa được sau khi tạo (`conversations`, `messages`, `quiz_attempts`, `user_level_rewards`): có `row_version` (bắt đầu 1, +1 mỗi lần sửa) (R11).
- [ ] Thời gian là `Long` epoch millis UTC; danh sách là `List<String>` (tự lưu JSON qua `Converters`); trạng thái là `String` từ `AppConstants` (R7–R9).
- [ ] Khóa ngoại tới bảng cha dùng `*_local_id` + `ForeignKey(onDelete = CASCADE)`; **không** dùng `OnConflictStrategy.REPLACE` cho bảng cha (06, Mục 6.4).
- [ ] Mọi lần ghi dữ liệu cần backup: `db.withTransaction { ghi bảng + outboxDao.enqueue(SyncEntity.X, uid, rowVersion) }` rồi `syncScheduler.enqueue()`.
- [ ] Thêm entity vào khối của mình trong `AppDatabase`, **tăng `version`**, thêm `provide…Dao` trong `AppModule`.
- [ ] Thêm dữ liệu mẫu cho bảng của mình vào `FakeDataSeeder` để cả nhóm thử được.

## 5. Quy ước Git và commit

### 5.1 Quy trình Git khi phát triển 1 chức năng

Các thành viên cần tuân thủ quy trình sau khi phát triển một chức năng:

1. **Cập nhật Main:** Chuyển sang nhánh `main` và Pull toàn bộ code mới nhất về máy.
2. **Tạo nhánh mới:** Tạo branch riêng cho chức năng cần phát triển, không làm việc trực tiếp trên `main`.
3. **Phát triển chức năng:** Tiến hành code theo yêu cầu được giao.
4. **Kiểm thử chức năng:** Build và Test để đảm bảo chức năng hoạt động đúng.
5. **Đồng bộ Main:** Pull hoặc Merge code mới nhất từ `main` vào nhánh chức năng hiện tại.
6. **Xử lý Conflict:** Kiểm tra và xử lý các xung đột (Conflict) nếu có.
7. **Kiểm thử lại:** Build và Test lại các chức năng liên quan, đảm bảo hệ thống hoạt động ổn định sau khi đồng bộ và xử lý Conflict.
8. **Commit Code:** Thực hiện commit theo đúng mẫu và quy ước commit của dự án.
9. **Push Branch:** Push code lên nhánh chức năng của mình.
10. **Tạo Pull Request:** Tạo PR từ nhánh chức năng vào `main`, mô tả rõ nội dung thay đổi và chờ Lead Review.

**Quy định bắt buộc:**

- Không phát triển chức năng trực tiếp trên nhánh `main`.
- Không Push hoặc Merge trực tiếp vào `main`.
- Mỗi chức năng cần có một branch riêng.
- Commit message phải tuân thủ đúng mẫu quy định của dự án.
- Tất cả thay đổi phải thông qua Pull Request.
- Chỉ Lead mới có quyền Approve và Merge Pull Request vào `main`.

### 5.2 Nhánh và commit

- Nhánh: `feature/<người>-<chức năng>`, vd `feature/b-chat`, `feature/c-quiz-play`. **Không commit thẳng lên `main`** — merge qua Pull Request.
- Commit message: `<loại>(<nhóm>): <mô tả ngắn>` — loại: `feat` (chức năng mới) · `fix` (sửa lỗi) · `refactor` · `docs`.
  Vd: `feat(chat): gửi câu hỏi kèm ảnh` · `fix(game): chấm sai câu điền chỗ trống`.
- **File dùng chung** — chỉ THÊM dòng vào khối của mình, không sắp xếp lại khối người khác:
  `AppModule.kt` · `RepositoryModule.kt` · `AppDatabase.kt` · `nav_main.xml` · `strings.xml` · `AppConstants.kt` · `ProfileDao.kt`.
- Không commit: `local.properties`, `app/google-services.json`, khóa AI / Supabase.
- **Thư viện / tài nguyên bên thứ ba chỉ KHAI BÁO, không đẩy lên git** — build trên máy sẽ tự tải về:
  Android → `build.gradle.kts` (Gradle) · Server → `.csproj` (NuGet) · thư viện front-end Web Admin → `Server_Web_Ai_Study_Mentor/libman.json` (LibMan, tự tải khi `dotnet build` vào `wwwroot/lib/`).
  Không chép file `.jar` / `.aar` / `.dll` / `.nupkg`, thư mục `libs/`, `node_modules/`, `wwwroot/lib/` vào repo (đã chặn trong `.gitignore`). Ngoại lệ duy nhất: `gradle/wrapper/gradle-wrapper.jar`.

### 5.3 Quy trình trước khi push (bắt buộc)

1. Commit các thay đổi trên nhánh của mình.
2. Lấy code mới nhất của nhánh gốc và merge vào nhánh hiện tại: `git fetch origin` ⇒ `git merge origin/main`.
3. Xử lý xung đột (nếu có) — với file dùng chung giữ khối của người khác, chỉ thêm khối của mình.
4. Kiểm tra sau merge: `./gradlew assembleDebug` phải thành công, chạy app (bản debug, dữ liệu giả) thử chức năng vừa làm.
5. Push nhánh lên remote ⇒ tạo Pull Request vào `main`.
6. **Điền COMMIT REPORT** (mẫu 5.4) vào mô tả Pull Request. Thiếu report ⇒ không merge.

### 5.4 Mẫu COMMIT REPORT

Chép nguyên mẫu dưới đây vào mô tả Pull Request rồi điền. Mục 3 (Database) chỉ ghi khi có thay đổi bảng / cột —
mọi thay đổi Database phải **báo Hieu** trước (để tăng `version` của `AppDatabase` một chỗ).

```markdown
# COMMIT REPORT – FEATURE

## 1. Thông tin chung
- **Tên nhánh:**
- **Tên chức năng:**
- **Commit message:**
- **Mô tả chức năng:**

## 2. Các thay đổi trong code

### 2.1. File được tạo mới (Create)
- `đường_dẫn/file`: Mục đích.

### 2.2. File được chỉnh sửa (Modify)
- `đường_dẫn/file`: Nội dung thay đổi và tác động.

### 2.3. File bị xóa (Delete)
- `đường_dẫn/file`: Lý do xóa.

## 3. Thay đổi Database
- **Có tác động đến Database:** Có / Không
- **Đề xuất thay đổi:**
  - Thêm bảng:
  - Sửa bảng:
  - Xóa bảng:
  - Thay đổi cấu trúc cột:
- **Ghi chú:** Chỉ ghi mục này khi có thay đổi Database.

## 4. Kiểm tra trước khi Push
- [ ] Đã kiểm tra code và các thay đổi.
- [ ] Đã kiểm tra chức năng hoạt động.
- [ ] Đã xử lý các xung đột (nếu có).
- [ ] Đã tiến hành Merge nhánh gốc vào nhánh hiện tại.
- [ ] Đã kiểm tra Merge thành công.
- [ ] Đã Commit các thay đổi.

## 5. Xác nhận Push
- **Đã Merge trước khi Push:** Có / Không
- **Đã kiểm tra sau Merge:** Có / Không
- **Đã Push lên Remote:** Có / Không

**Ghi chú:**
```

## 6. Giai đoạn demo chưa có

Server, đồng bộ (dòng `outbox` đứng ở `PENDING` là đúng), Retrofit Api, Firebase, Supabase Storage — xem `09`, Mục 4.
