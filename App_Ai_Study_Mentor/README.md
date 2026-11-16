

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

### 3.1 Hợp đồng dữ liệu phần D — điểm giao với B/C

Theo `06` Mục 3/5/6.1 và `09` Mục 3. Chữ ký dùng chung:

```kotlin
suspend fun addXp(sourceType: String, sourceRefUid: String, xpAmount: Int): AppResult<Int>
suspend fun hasXpToday(sourceType: String, sourceRefUid: String): Boolean
```

- Gọi từ **UseCase**, qua `IGamificationRepository`. Nguồn dùng `AppConstants.XpSourceType`.
- `sourceRefUid` là **UUID của bản ghi nguồn**, không truyền `localId`, không sinh UUID mới mỗi lần gọi.
  Riêng ví dụ `addXp("chat", messageLocalId, 5)` ở `06` Mục 9.1 được cụ thể hóa thành **UID tin nhắn AI**
  theo R4 và dữ liệu mẫu hiện tại.
- `Success(n)` là số XP **thực cộng**, `Success(0)` khi trùng / hết lượt ngày hoặc XP đầu vào bằng 0.
  XP âm, nguồn sai hoặc UID không hợp lệ trả `VALIDATION_ERROR`; chưa có hồ sơ trả `NO_DATA`.
- `hasXpToday` chỉ đọc ledger trong ngày Việt Nam (`DateUtils.VN_ZONE`), phục vụ kiểm tra / hiển thị.
  **Implementation của addXp vẫn phải kiểm tra trùng và ghi trong một transaction**, kể cả caller đã kiểm tra trước.
  Không tạo ledger / đổi streak khi cộng 0; chỉ hẹn đồng bộ sau khi commit.
- B lưu câu trả lời thành công rồi cộng XP. C phân biệt lượt đầu / làm lại, tính XP và lưu `xp_earned`;
  retry trả 0 không được ghi đè XP đã lưu của lượt làm trước đó.

| Nguồn | sourceRefUid | XP do UseCase truyền | Giới hạn |
|---|---|---|---|
| `CHAT` | UID tin nhắn **AI** đã lưu | `Xp.CHAT` = 5 | Một lần cho tin nhắn; không thưởng improve |
| `PRACTICE` | UID attempt DONE đầu tiên được thưởng | `Xp.PRACTICE_PER_CORRECT` × số câu đúng | Một lần cho attempt; C bảo đảm là lượt đầu |
| `QUIZ` | UID attempt DONE đầu tiên được thưởng | Cấu hình `xp.stage_reward` (mặc định 20/40/60, EXAM 50) | Một lần cho attempt; C bảo đảm là lượt đầu |
| `REVIEW` | UID hội thoại | `Xp.REVIEW` = 2 | Một lần / hội thoại / ngày Việt Nam |
| `RETAKE` | UID **quiz**, không phải UID attempt | `Xp.RETAKE` = 2 | Một lần / quiz / ngày Việt Nam |

DTO giữ đúng vị trí trong `06`:

- `history/`: `HistoryItemDto`, `SubjectCountDto`.
- `progress/`: `ProgressSummaryDto` (kèm số liệu theo ngày), `InsightDto`.
- `gamification/`: `XpStatusDto`, `LeaderboardDto`.
- `config/LevelRewardDto`, `record/XpEntryDto`, `record/UserRewardDto` chuẩn bị cho cấu hình / đồng bộ sau này.

Các trường và quy ước được mô tả trong KDoc của DTO / interface. DTO dùng thời gian ISO 8601 UTC;
tham số lọc Room dùng epoch millis UTC; ngày biểu đồ và giới hạn ngày XP theo giờ Việt Nam.
Theo `06` Mục 6.1 (D11), `reviewTimeMillis` là thời gian **làm lại quiz**; hiện chưa đo thời gian đọc câu trả lời AI.

Đã có `GamificationRepositoryImpl` và binding Hilt cho `IGamificationRepository`. B/C inject interface
vào UseCase để cộng XP thật trong Room. Đã có HistoryRepositoryImpl; Progress triển khai ở bước sau.
Chưa thêm API server; `getLeaderboard()` trả `NO_DATA`, bảng xếp hạng vẫn ẩn ở demo.

### 3.2 Lõi XP và kiểm thử phần D

- `LevelCalculator`: mốc cấu hình tăng dần, fallback mặc định khi cấu hình lỗi; sau mốc cuối ×2,
  tránh tràn Long. Ví dụ 117 XP ⇒ Lv2, đạt 17/150 XP trong cấp hiện tại.
- `addXp`: transaction gồm kiểm tra trùng, ledger, hồ sơ (chỉ field XP/level/streak), mở các reward
  đủ cấp, Outbox. Cùng UUID được chuẩn hóa trước khi kiểm tra trùng; tổng XP tính từ ledger.
- Streak đếm các ngày có XP theo Việt Nam, mỗi ngày chỉ tính một lần. Hoạt động gần nhất hôm qua
  vẫn giữ chuỗi; bỏ trọn một ngày thì về 0. Flow XP tự đọc lại khi sang ngày hoặc dữ liệu/cấu hình đổi.
- Nhận thưởng có thể gọi lại an toàn; `claimedAt` và `rowVersion` chỉ đổi ở lần nhận đầu.
  Lỗi transaction rollback toàn bộ. Lỗi hẹn backup sau commit vẫn giữ kết quả thành công và Outbox.
- Không đổi bảng/cột/version DB. Danh mục thưởng demo đã có trong `FakeDataSeeder`, giữ nguyên.

Kiểm thử hiện tại: dự án dùng Hilt và XML Views; trước phần D chưa có test/dependency test.
Bổ sung JUnit4 và AndroidX Test Runner cho phạm vi logic/Room, chưa kiểm thử giao diện.
Constructor nội bộ cho phép thay clock và việc hẹn backup; các DAO và transaction vẫn là Room thật.
`GamificationTestRunner` dùng Application rỗng để không chạy seed/đăng nhập của app.
Test tạo DB **trong bộ nhớ riêng**, không xóa/sửa DB dữ liệu demo trên máy.

Chạy trong `App_Ai_Study_Mentor/`:

```text
./gradlew :app:testDebugUnitTest :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest
```

Unit test kiểm tra mốc level, cấu hình lỗi, XP lớn. Test trên thiết bị kiểm tra cộng đồng thời,
giới hạn qua 00:00 Việt Nam, streak, mở/nhận thưởng, version Outbox, rollback khi SQLite lỗi,
cấu hình Room và lỗi hẹn backup. Chưa có kiểm thử mã hóa SQLCipher trong nhóm test này.
Dependency test được ghim theo [JUnit4](https://junit.org/junit4/dependency-info.html) và
[AndroidX Test Runner](https://developer.android.com/jetpack/androidx/releases/test#runner-1.7.0).

### 3.3 Lịch sử, Bookmark và ôn tập offline (D)

- `HistoryRepositoryImpl` đọc Room qua khối D của `ConversationDao`; không sửa truy vấn B,
  không đổi bảng/cột/version. `HistoryRow` chỉ là projection để đổi epoch millis sang DTO ISO.
- Tìm kiếm chuỗi con trong tin nhắn, kết hợp lọc môn; `%`, `_`, `\\` được hiểu là ký tự thường.
  Mỗi hội thoại chỉ hiện một lần, sắp theo cập nhật mới nhất rồi localId giảm dần.
- Thống kê môn chỉ đếm tin nhắn user, giữ nhóm chưa xác định môn. Gợi ý ôn tập của MVP dùng
  title/summary hội thoại, xếp theo số câu hỏi rồi lần cập nhật; chưa phân cụm chủ đề bằng AI.
- Bookmark thuộc **tin nhắn AI**, không phải `conversations.is_favorite`. Đảo trạng thái,
  tăng rowVersion và xếp Outbox message cùng transaction; gỡ bookmark vẫn giữ nguyên câu trả lời.
- Luồng: tab Lịch sử → tìm/lọc hoặc chọn gợi ý → đọc lại hội thoại → chọn **Hoàn tất ôn tập**.
  UseCase kiểm tra còn hội thoại và có câu trả lời AI, rồi gọi `addXp(REVIEW, conversation.uid, 2)`.
  Mở danh sách / xem gợi ý / đổi bookmark không tự thưởng XP.
- Tab Lịch sử → **Đã đánh dấu** → mở hội thoại sẽ cuộn tới câu trả lời đã chọn.
  Các màn dùng ViewModel → UseCase → Repository, đủ loading/empty/error, có nút thử lại.
  Từ khóa/bộ lọc dùng SavedStateHandle; RecyclerView chờ dữ liệu trước khi khôi phục vị trí cuộn.
- B chưa có ChatFragment: `ConversationReviewFragment` trong `ui/history/` là màn đọc lại của D,
  không soạn tin nhắn / gọi AI / tạo Practice. Các UseCase đọc hỗ trợ cũng nằm trong `usecase/history/`.
  Nội dung Markdown, bảng và công thức block dùng thư viện Markwon đã có. Tệp đính kèm có nhãn,
  chưa có trình xem ảnh/PDF trong màn ôn tập.

Kiểm thử bổ sung: `HistoryUseCasesTest` dùng Fake Repository cho điều kiện ôn tập và lỗi/cancellation;
`HistoryRepositoryTest` dùng Room in-memory trên thiết bị cho tìm kiếm ký tự đặc biệt, lọc môn,
thứ tự, thống kê, bookmark/Outbox, rollback, cập nhật Flow và cộng XP ôn tập thật.
Chạy cùng hai lệnh kiểm thử ở Mục 3.2; dữ liệu test tách khỏi dữ liệu demo.
RecyclerView khai báo trực tiếp theo [AndroidX](https://developer.android.com/jetpack/androidx/releases/recyclerview).

### 3.4 Ghép phần D với cập nhật Auth / Game của A và C

- Giữ đăng nhập email/Google/Facebook của A và các màn Game/Quiz của C.
- Hilt dùng `GamificationRepositoryImpl` thật của D cho cả ôn tập và nộp bài;
  bỏ binding XP tạm. Lớp tên cũ `TempGamificationRepository` chỉ còn chuyển tiếp sang implementation thật.
  `TempAiRepository` vẫn phục vụ Game trong lúc chờ phần AI của B.
- Lượt đầu Game/Practice tham chiếu UID attempt; làm lại tham chiếu UID quiz để thống nhất giới hạn ngày.
  Các kiểm thử của C đã dùng interface đầy đủ của D và kiểm tra đúng loại UID.
- Giữ các hằng số `XpSource` của C và `XpSourceType` của D cùng giá trị để tương thích các chỗ gọi hiện có.
  JUnit chỉ khai báo một lần trong version catalog; giữ các dependency test trên thiết bị của D.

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
