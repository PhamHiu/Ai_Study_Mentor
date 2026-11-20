

# AI Study Mentor — App Android

App cho Student. Kiến trúc MVVM, **ghi Room trước, đồng bộ sau**. Tài liệu gốc:
`../document/project_structure/06_Cau_Truc_Android_MVVM.md` (kiến trúc) · `09_Phan_Cong_Android.md` (phân công).

UI phần D hiện đối chiếu [Prototype V5 & Brand Colors](../document/prototype/AI_Study_Mentor_Prototype_V5_Brand_Colors.html).
Home dùng hai ô lượt còn lại; Progress ưu tiên nhận xét, tổng quan bốn chỉ số và tab Hoạt động/Môn học/Dạng câu.
Số liệu lấy từ repository; không chép số demo hoặc tự gọi AI khi mở màn. Chi tiết kỳ học và nhận xét mở rộng giữ lựa chọn qua SavedStateHandle.
Chuông và bảng xếp hạng tiếp tục ẩn theo 09 mục 4.2. Không đổi luật XP, quota hoặc schema Room.
Typography phần D theo [Quy chuẩn Font & Cỡ chữ](../document/prototype/Quy_Chuan_Font_Size.md): Lexend cho tiêu đề, Be Vietnam Pro cho nội dung; cỡ chữ tập trung trong `styles_part_d.xml`. Lưới thưởng tự giảm số cột theo độ rộng/cỡ chữ, số liệu ba cột dùng bậc 18sp; biểu đồ lấy cỡ caption đã áp dụng fontScale.

## 1. Chạy app

1. Mở **thư mục `App_Ai_Study_Mentor/`** bằng Android Studio (không mở thư mục gốc của repo).
2. Chép `local.properties.example` thành `local.properties` rồi điền khóa (xin Hieu qua kênh riêng — **không commit**).
3. Gradle Sync ⇒ chọn emulator ⇒ Run. Bản debug mở **thẳng Home** (đăng nhập giả) và Room đã có **dữ liệu mẫu** để thử chức năng.
4. Dữ liệu gốc chỉ nạp khi chưa có hồ sơ. Fixture Progress tự bổ sung **một lần** vào tài khoản demo trên bản đã cài, không cần xóa dữ liệu app; xem Mục 3.8.

| Khóa trong `local.properties` | Dùng cho | Bắt buộc? |
|---|---|---|
| `sdk.dir` | Android SDK (Android Studio tự điền) | Có (không có file `local.properties` vẫn chạy được bản debug với dữ liệu giả) |
| `SUPABASE_URL`, `SUPABASE_ANON_KEY` | Đăng ký / đăng nhập | Khi làm / chạy Auth |
| `GOOGLE_WEB_CLIENT_ID` | Đăng nhập Google (Client ID loại "Web application" trên Google Cloud) | Khi chạy đăng nhập Google |
| `DEEPSEEK_KEY_MAIN`, `DEEPSEEK_KEY_CONTENT`, `OPENAI_API_KEY` | Gọi AI ở bản debug | Khi làm / chạy AI |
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
// Nộp bài C: chốt XP thực và xp_earned nguyên tử, có thể gọi lại khi lỗi.
suspend fun settleAttemptXp(attemptLocalId: Long, sourceType: String, xpAmount: Int): AppResult<Int>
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
- Chat dùng lõi ghi XP nội bộ dùng chung với `addXp` để lưu câu trả lời + XP nguyên tử (Mục 3.9).
  C và màn Practice của B lưu bài DONE với `xp_earned = null`, sau đó gọi
  `settleAttemptXp`: ledger, profile, reward, XP thực của attempt và Outbox commit/rollback cùng nhau.
  `null` = chưa chốt, có thể thử lại; `0` = đã chốt không nhận XP; `>0` = XP thực đã cộng.
  Gọi lại trả XP đã chốt, không ghi đè bằng 0 hay cộng lại vào ngày khác. Giới hạn ngày tính lúc cộng XP.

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
Theo `06` Mục 6.1 (D11), `reviewTimeMillis` giữ nghĩa **làm lại quiz**.
F31 dùng trường riêng `answerReviewTimeMillis` đo đọc lại câu trả lời từ bản DB 6 (Mục 3.15).

Đã có `GamificationRepositoryImpl` và binding Hilt cho `IGamificationRepository`. B/C inject interface
vào UseCase để cộng XP thật trong Room. Đã có HistoryRepositoryImpl và ProgressRepositoryImpl đọc dữ liệu thật từ Room.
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
- Tìm kiếm chuỗi con trong tiêu đề/tin nhắn, kết hợp lọc môn; `%`, `_`, `\\` được hiểu là ký tự thường.
  Mỗi hội thoại chỉ hiện một lần, sắp theo cập nhật mới nhất rồi localId giảm dần.
- Thống kê môn chỉ đếm tin nhắn user, giữ nhóm chưa xác định môn. Gợi ý ôn tập của MVP dùng
  title/summary hội thoại, xếp theo số câu hỏi rồi lần cập nhật; chưa phân cụm chủ đề bằng AI.
- Bookmark thuộc **tin nhắn AI**, không phải `conversations.is_favorite`. Đảo trạng thái,
  tăng rowVersion và xếp Outbox message cùng transaction; gỡ bookmark vẫn giữ nguyên câu trả lời.
- Luồng: Lịch sử → tìm/lọc → Chat của B (`conversationLocalId`); biểu tượng bookmark ở góc trên
  → kho câu trả lời đã lưu → màn đọc lại của D → **Hoàn tất ôn tập**.
  UseCase kiểm tra còn hội thoại và có câu trả lời AI, rồi gọi `addXp(REVIEW, conversation.uid, 2)`.
  Mở danh sách / xem gợi ý / đổi bookmark không tự thưởng XP.
- Nút màn ôn chỉ ghi **+2 XP** sau khi đọc ledger xác nhận chưa nhận trong ngày Việt Nam.
  Đã nhận thì ghi **Tiếp tục ôn tập**, vẫn cho đọc/xác nhận lại; chưa xác định hoặc đọc lỗi dùng nhãn
  **Hoàn tất ôn tập** không hứa XP. Trạng thái cập nhật sau khi cộng XP, mở lại và qua 00:00 Việt Nam.
  SavedState của lần ôn trước không thay kết quả đọc ledger; transaction cộng XP vẫn là điểm chốt.
- Điểm giao Exam của C: hộp xác nhận nộp thuộc vòng đời view làm bài, chỉ mở một hộp;
  đóng khi bắt đầu nộp, trước điều hướng Kết quả và khi hủy view. Yêu cầu xác nhận đến muộn
  trong lúc đang/đã nộp bị bỏ qua. Không đổi luật chấm điểm, thời hạn hoặc XP của C.
- Tab Lịch sử → **Đã đánh dấu** → mở hội thoại sẽ cuộn tới câu trả lời đã chọn.
  Các màn dùng ViewModel → UseCase → Repository, đủ loading/empty/error, có nút thử lại.
  Từ khóa/bộ lọc dùng SavedStateHandle; RecyclerView chờ dữ liệu trước khi khôi phục vị trí cuộn.
- `ConversationReviewFragment` trong `ui/history/` là màn đọc lại của D,
  không soạn tin nhắn / gọi AI / tạo Practice. ChatFragment của B mở từ Home hoặc danh sách History.
  Các UseCase đọc hỗ trợ cũng nằm trong `usecase/history/`.
  Nội dung Markdown, bảng và công thức block dùng thư viện Markwon đã có.
  Xem ảnh/PDF trong Chat và màn ôn tập bằng trình xem cục bộ ở Mục 3.18.

Kiểm thử bổ sung: `HistoryUseCasesTest` dùng Fake Repository cho điều kiện ôn tập và lỗi/cancellation;
`HistoryRepositoryTest` dùng Room in-memory trên thiết bị cho tìm kiếm ký tự đặc biệt, lọc môn,
thứ tự, thống kê, bookmark/Outbox, rollback, cập nhật Flow và cộng XP ôn tập thật.
Chạy cùng hai lệnh kiểm thử ở Mục 3.2; dữ liệu test tách khỏi dữ liệu demo.
RecyclerView khai báo trực tiếp theo [AndroidX](https://developer.android.com/jetpack/androidx/releases/recyclerview).

### 3.4 Ghép phần D với cập nhật Auth / Game của A và C

- Giữ đăng nhập email/Google/Facebook của A và các màn Game/Quiz của C.
- Hilt dùng `GamificationRepositoryImpl` thật của D cho cả ôn tập và nộp bài;
  bỏ binding XP tạm. Lớp tên cũ `TempGamificationRepository` chỉ còn chuyển tiếp sang implementation thật.
  Sau khi ghép main, AI dùng `AiRepositoryImpl` và Chat dùng `ChatRepositoryImpl` của B;
  không còn binding AI tạm. Giữ nguyên các truy vấn B và thêm truy vấn D trong ConversationDao.
- `IAiRepository.insight(statsSummary)` đã có; dùng InsightDto của B với
  `summary`, `strengths`, `weakAreas`, `recommendations`. D sẽ nối GetInsightsUseCase ở bước tiếp theo.
- Lượt đầu Game/Practice tham chiếu UID attempt; làm lại tham chiếu UID quiz để thống nhất giới hạn ngày.
  Các kiểm thử của C đã dùng interface đầy đủ của D và kiểm tra đúng loại UID.
- Giữ các hằng số `XpSource` của C và `XpSourceType` của D cùng giá trị để tương thích các chỗ gọi hiện có.
  JUnit chỉ khai báo một lần trong version catalog; giữ các dependency test trên thiết bị của D.

### 3.5 Chốt XP bài làm và quy ước Progress (D/C)

- `SubmitQuizUseCase` giữ điểm/câu trả lời khi XP lỗi, trả `xpPending = true`.
  Màn Kết quả hiện thông báo và nút **Thử cộng XP lại**; gọi lại cùng attempt, không tạo lượt mới.
- `GameRepositoryImpl` lưu DONE + Outbox trước, kiểm lại lượt đầu trong transaction.
  Lỗi hẹn backup sau commit không làm bài mất trạng thái đã lưu.
- `settleAttemptXp` đọc nguồn từ lượt đã lưu để kiểm tra, dùng UID attempt cho QUIZ/PRACTICE,
  UID quiz cho RETAKE. Kết quả đã chốt không sửa lại; XP đầu vào vẫn do UseCase tính.
- Test bổ sung: trả 0, lỗi rồi thử lại, khôi phục lượt chờ sau khi tạo lại UseCase, cancellation,
  cộng đồng thời, giới hạn retake, rollback toàn bộ nếu Outbox attempt lỗi, lỗi hẹn backup.
  Không đổi schema/version DB, không cần bảng trạng thái XP mới.
- **Độ chính xác (F30/D5):** chỉ lượt DONE đầu tiên mỗi quiz trên toàn lịch sử
  (`completedAt` tăng dần, hòa thì `localId`), sau đó mới lọc khoảng thời gian.
  Đếm đáp án `selectedAnswer` không null/rỗng sau trim; dòng chỉ đánh dấu ghi nhớ không tính.
  Không dùng cờ XP để chọn lượt; không có đáp án thì hiển thị chưa có dữ liệu.
- **Thời gian làm lại quiz (D11):** tổng `max(completedAt - startedAt, 0)` của lượt DONE sau lượt đầu.
  Giữ ở `reviewTimeMillis`; F31 đọc lại câu trả lời dùng `answerReviewTimeMillis` riêng (Mục 3.15).
  UI có nhãn Thời gian ôn tập / Đọc lại câu trả lời, và dòng phụ Làm lại bài.
- Tổng lượt hoàn tất gồm mọi DONE có `completedAt`, kể cả làm lại/chưa chốt XP.
  Lọc `[from, until)`; biểu đồ ngày theo `Asia/Ho_Chi_Minh`. Quy ước này cũng áp dụng DTO theo ngày.
  `ProgressRepositoryImpl` và màn Progress đã áp dụng quy ước này (Mục 3.8).

- Ghép main `80269e3` (C): nộp trắng chốt 0 XP, không giữ suất thưởng đầu tiên và không tiêu lượt retake.
  Bài có đáp án vẫn chốt XP thực qua `settleAttemptXp`; repository kiểm lại `hasRewardedAttempt`
  trong transaction, gồm cả lượt đã giữ suất nhưng XP đang chờ. Giữ test nộp đồng thời, lỗi/thử lại,
  nộp trắng rồi làm thật và giới hạn trả lời/giờ Exam của C. Không sửa luật thống kê lượt DONE đầu tiên.

### 3.6 Home đọc dữ liệu Room (D)

- `GetHomeSummaryUseCase` kết hợp `IGamificationRepository.observeXpStatus()` và
  `IHistoryRepository.observeFrequentTopics(3)`. Chỉ đọc dữ liệu; không gọi AI/server hay cộng XP.
- `HomeViewModel` chỉ gọi UseCase, trả StateFlow loading/empty/error/success và có thử lại.
  Chưa có profile là empty; profile 0 XP, 0 streak và không có chủ đề vẫn hiển thị Home bình thường.
- Hiển thị tổng XP, level, thanh tiến trình trong cấp, XP còn thiếu, streak hiện tại/dài nhất.
  Ví dụ 117 XP: cấp 2, đạt 17/150 XP trong cấp này, còn 133 XP lên cấp 3.
  Tính phần trăm bằng số thực để tránh nhân tràn Long; mốc kế null thì hiện mốc cao nhất.
- `HomeFragment` collect theo lifecycle, dùng lại HistoryAdapter và màn đọc lại của D.
  Ghi nhớ vị trí cuộn qua SavedStateHandle, chỉ khôi phục sau khi danh sách sẵn sàng.
- Lối tắt Game/Lịch sử dùng back stack của các tab; Ôn đã lưu mở Bookmark.
  Chạm chủ đề chỉ mở hội thoại; xác nhận ôn ở màn đọc lại mới nhận +2 XP.
  Nút Câu hỏi mới mở ChatFragment của B qua action_home_to_chat; nút Phần thưởng mở RewardFragment.
- Room thay đổi sau ôn tập/nộp bài hoặc khi sang ngày Việt Nam sẽ cập nhật Home qua Flow.
  Không cần tải lại thủ công, không phụ thuộc kết nối mạng.
- Test: GetHomeSummaryUseCaseTest (Fake Repository), HomeSummaryIntegrationTest (Room in-memory)
  kiểm tra chủ đề/XP cập nhật trên cùng subscription, ôn tập +2 XP, nộp bài lên cấp, thiếu profile.
  Chạy cùng lệnh ở Mục 3.2. Không thay schema/version DB hay dependency.

### 3.7 Cấp độ và bộ sưu tập phần thưởng (D)

- `GetXpStatusUseCase`, `GetRewardsUseCase`, `ClaimRewardUseCase` dùng
  `IGamificationRepository` đã có; không thêm API, bảng/cột/version hay dependency.
- Trạng thái theo `user_level_rewards`: chưa có dòng = **Còn khóa**,
  `unclaimed` = **Được nhận**, `claimed` = **Đã nhận**.
  Danh mục sắp theo cấp rồi rewardId; trạng thái lạ không cho bấm Nhận.
- `RewardViewModel` chỉ gọi UseCase, giữ loading/empty/error/retry và danh sách ID đang nhận.
  Mỗi phần thưởng chỉ có một lời gọi nhận đang chạy. Repository vẫn kiểm tra điều kiện/idempotency.
  Lỗi giữ trạng thái chưa nhận để bấm lại; thành công hiển thị trạng thái mới từ Flow Room.
- `RewardFragment` + adapter hiển thị cấp/XP/tiến trình, loại avatar/theme/badge và trạng thái.
  Header và danh sách cùng cuộn bằng ConcatAdapter; giải phóng adapter khi hủy View.
  Màn con tự chừa inset đáy vì BottomNav ẩn. Danh mục rỗng vẫn xem được cấp/XP.
- Home và tab Tiến độ đều mở cùng RewardFragment; Back quay lại màn nguồn.
  Tab Tiến độ hiển thị thống kê/biểu đồ ở Mục 3.8 và giữ lối tắt phần thưởng.
- Nhận thưởng chỉ cập nhật user_reward + Outbox trong transaction có sẵn,
  không cộng XP và không đổi ảnh đại diện/giao diện đang dùng.
  Test UseCase dùng Fake Repository; test Room kiểm tra luồng khóa → mở → nhận, gọi lại an toàn,
  giữ nguyên hồ sơ/XP và đúng Outbox. Chạy cùng lệnh kiểm thử ở Mục 3.2.

**Áp dụng avatar đã nhận — F35:**

- `EquipAvatarUseCase` gọi điểm mở rộng `IRewardAvatarRepository`, được hiện thực bởi
  `GamificationRepositoryImpl`. Giữ nguyên interface XP của B/C và nghiệp vụ hồ sơ của A.
  Chỉ avatar có trạng thái `claimed`, loại `avatar` và mã được app hỗ trợ mới được dùng.
  Nhận thưởng không tự áp dụng; dùng avatar không nhận hộ hay cộng XP.
- `RewardAvatar` ánh xạ `avatar_owl` / `avatar_astronaut` sang URI tài nguyên ổn định theo tên:
  `android.resource://com.aistudymentor/drawable/ic_d_owl` / `ic_d_astronaut`.
  Lưu vào cột `users.url_avt` đã có; chỉ sửa avatar, updated_at và row_version,
  xếp Outbox profile cùng transaction. Không thêm bảng/cột/version hoặc dùng app_settings.
  Dữ liệu URI này là tài nguyên đóng gói của Android, không phải URL ảnh công khai cho Web Admin.
- Reward bám prototype m-level: avatar đã nhận có nút **Dùng / Đang dùng**, chặn nhấn liên tiếp;
  header có **Dùng avatar mặc định** để xóa lựa chọn về null.
  Home, Hồ sơ và header Reward theo dõi Room qua GetEquippedAvatarUseCase nên tự cập nhật offline,
  giữ lựa chọn sau khi mở lại; đổi tài khoản theo quy trình A xóa Room thì không kế thừa avatar cũ.
  Mã/URL avatar ngoài danh sách hỗ trợ dùng hiển thị mặc định, không tự ghi đè dữ liệu đang có.
- Gọi lại cùng lựa chọn không tăng version/ghi Outbox. Lỗi lưu rollback cả avatar và Outbox;
  lỗi hẹn backup sau commit vẫn giữ lựa chọn. Các field tên/môn/XP/level/streak và trạng thái thưởng được giữ.
- Test: EquipAvatarUseCaseTest (ID, reset, lỗi/cancellation, URI ổn định) và RewardAvatarRepositoryTest
  (Room in-memory: quyền sở hữu, loại/value không hỗ trợ, gọi đồng thời, giữ XP/hồ sơ,
  rollback/thử lại, khôi phục/reset và đổi tài khoản). Bộ test tự động không gọi AI.

**Áp dụng theme đã nhận — F35, giai đoạn app độc lập:**

- `IRewardThemeRepository` / `RewardThemeRepositoryImpl`, `EquipThemeUseCase` và
  `GetEquippedThemeUseCase` là điểm mở rộng D. Không thay hợp đồng XP của B/C.
  Chỉ reward loại theme, trạng thái claimed và mã `theme_ocean` / `theme_galaxy` được dùng.
  UI có **Dùng / Đang dùng** và **Dùng giao diện mặc định**, chặn thao tác trùng.
- Lựa chọn là **preference cục bộ theo user_uid**, mã hóa bằng SecureStorage, khóa riêng
  `reward_theme.v1.<user_uid>`. Lưu rewardId + rewardValue để kiểm lại danh mục và quyền sở hữu.
  Đọc/ghi trên Dispatchers.IO; ghi commit thành công mới phát theme mới.
  Mặc định hoặc chọn lại cùng lựa chọn không ghi thừa; lỗi lưu giữ lựa chọn cũ và cho thử lại.
- Room chỉ kiểm hồ sơ, danh mục và quyền claimed. Không sửa XP, profile, trạng thái thưởng,
  Outbox hay app_settings; không đổi schema/version/dependency. Đổi tài khoản không lấy theme của
  tài khoản trước. Khi chưa có hồ sơ, cấu hình không hợp lệ hoặc chưa có lại quyền sở hữu sau reset
  Room thì dùng mặc định; quyền được khôi phục thì có thể đọc lại lựa chọn đã lưu cho đúng tài khoản.
- Mặc định giữ palette prototype hiện có. Đại dương dùng xanh biển, Thiên hà dùng tím;
  cả hai theo sáng/tối hệ thống. `attrs_reward_theme.xml`, `themes_rewards.xml` và bản values-night
  cung cấp palette; Material và XML đọc cùng attr, Kotlin UI dùng ThemeColors.
  Màu literal cũ của Chat được giữ nguyên ở theme mặc định và ánh xạ cho hai palette mới;
  không đổi layout, nghiệp vụ Chat/Game, màu đúng/sai hoặc logo thương hiệu.
- MainViewModel đọc theme qua UseCase. MainActivity giữ splash khi chưa biết lựa chọn,
  áp dụng style trước khi inflate layout và recreate khi theme đổi. Navigation/ViewModel/view state
  dùng cơ chế khôi phục hiện có; thay đổi XP/avatar không tự recreate vì Flow theme distinct.
- Test: ThemeUseCasesTest (ID/reset/lỗi/cancellation/đọc không ghi), RewardThemeRepositoryTest
  (10 tình huống Room in-memory + preference giả: quyền, đồng thời, lưu/khôi phục, đổi tài khoản,
  lỗi/thử lại, cấu hình thay đổi, dữ liệu lỗi, không đổi Room), ThemePaletteTest (ba theme × hai
  chế độ: màu mặc định, Material, tương phản chữ, inflate layout/selector/drawable).
- Preference theme **chưa backup lên server/chưa khôi phục khi đổi máy** (F46 giai đoạn sau).
  Không coi đây là dữ liệu đã đồng bộ. Nếu bổ sung schema/API cho tùy chọn user thì thống nhất với A/Hieu
  theo quy trình trước khi làm.
- Để chạy test trên điện thoại mà giữ app demo, build APK rồi cài đè bằng `adb install -r -t`
  cho app-debug.apk và app-debug-androidTest.apk; chạy `am instrument` với GamificationTestRunner.
  Không dùng lệnh uninstall/clear; các test này dùng DB riêng trong bộ nhớ và không gọi AI.
- Xác minh 17/11/2026: assembleDebug, testDebugUnitTest và assembleDebugAndroidTest thành công.
  Cài đè giữ dữ liệu trên OPPO CPH2531; chạy trực tiếp 21 test (10 theme, 3 palette, 8 avatar), đều pass.
  Mở lại Home/Reward bình thường; tài khoản demo vẫn 117 XP/cấp 2, theme còn khóa đúng cấp.
  Không nâng XP/nhận thưởng trên dữ liệu demo để thử.
- Xác minh bổ sung 18/11/2026: bản debug opt-in `-Pf35Verification=true` dùng package riêng
  `com.aistudymentor.f35check`, ép đăng nhập giả và bỏ khóa AI. Seeder thêm XP một lần đủ cấp 6;
  repository thật mở thưởng, người thử vẫn bấm Nhận/Dùng. Không sửa dữ liệu app chính.
  OPPO: nhận/dùng cả hai avatar và hai theme; cập nhật Home/Hồ sơ, giữ lựa chọn khi xoay máy
  và mở lại; reset mặc định giữ XP và trạng thái đã nhận.
- Đã sửa lỗi splash che Home khi khởi động lại với theme đã lưu: đợi theme đầu tiên trước khi inflate,
  chỉ recreate cho các lần đổi sau; giữ splash đến khi nav graph sẵn sàng.
  Build/unit test ở cả chế độ thường và opt-in thành công; 29 test thiết bị đều pass.
  Chi tiết và cách tái hiện: [kiểm tra F35](../document/project_structure/Part_D_Ap_Dung_Phan_Thuong_F35.md).
  Kiểm tra thủ công dùng tài khoản giả trên DB riêng; chưa xác minh tài khoản Supabase thật hoặc đổi máy.

### 3.8 Tiến độ từ Room và dữ liệu mẫu (D)

- `ProgressRepositoryImpl` đọc snapshot trong một transaction, theo dõi thay đổi của
  `messages`, `conversations`, `quiz_attempts`, `quiz_answers`; không gọi mạng/AI hay ghi Outbox.
  Truy vấn chỉ thêm ở khối D của ConversationDao/AttemptDao; projection không phải bảng mới.
- Tổng câu hỏi và môn đếm tin nhắn user (gồm cả chờ/lỗi AI); giữ nhóm chưa xác định môn.
  Lượt DONE có completedAt mới được tính. Độ chính xác/thời gian làm lại tuân thủ Mục 3.5,
  kể cả lượt đầu ngoài kỳ, hòa timestamp và XP chưa chốt.
- `GetProgressSummaryUseCase` lọc tuần lịch T2–CN, tháng lịch hoặc tất cả theo giờ Việt Nam.
  Mốc UTC nửa mở [from, until); tự tính lại khi qua ngày. ViewModel chỉ gọi UseCase,
  lưu bộ lọc/vị trí cuộn bằng SavedStateHandle; UI collect theo lifecycle, có loading/empty/error/retry.
- Progress hiển thị câu hỏi AI, độ chính xác lượt đầu, số đáp án đúng/đã trả lời,
  tổng lượt hoàn tất và **Thời gian làm lại bài**. Không có đáp án hiển thị chưa có dữ liệu.
  Biểu đồ cột dùng MPAndroidChart đã có, có số liệu chữ để đọc; thống kê môn có thanh so sánh.
  Tuần/tháng bổ sung ngày 0; Tất cả chỉ hiển thị các ngày có hoạt động đã lưu.
  Lối tắt mở RewardFragment. Nhận xét AI (F32) gọi khi người dùng bấm nút; xem Mục 3.11.
  Không có nhận xét giả trên UI.
- `src/debug/.../ProgressSampleSeeder.kt` là **script seed Kotlin qua DAO thật**, chạy tự động
  từ FakeDataSeeder trước khi phiên demo được phát. Marker UID ổn định của game + transaction
  giúp chỉ nạp một lần; chạy lại không nhân đôi, không ghi đè dữ liệu hiện có.
  Chỉ chạy cho FakeAccount khi USE_FAKE_DATA=true, không có trong release.
- Fixture thêm 10 câu hỏi ở các ngày khoảng 35/8/1/0 ngày trước, 3 lượt đầu + 3 lượt làm lại,
  4 câu/lượt. Lượt đầu đúng lần lượt 3/4, 2/4, 1/4; làm lại đúng 4/4 để phát hiện lỗi tính độ chính xác.
  Tổng riêng fixture: 6/12 đáp án đầu đúng, 18 phút làm lại; có môn chưa phân loại.
  Các attempt cố ý `xpEarned=null` để thử trạng thái đã nộp nhưng XP chờ chốt. Seed không sửa ledger,
  profile hay phần thưởng đã nhận; nếu thử nút chốt XP của C thì XP thực sẽ được repository cộng.
- Test: GetProgressSummaryUseCaseTest (mốc tuần/tháng/VN, kỳ không giới hạn, dữ liệu đổi/lỗi);
  ProgressRepositoryTest (Room thật, biên lọc, lượt đầu toàn lịch sử, cờ XP, câu bỏ trống,
  thời gian âm, hòa timestamp và Flow snapshot); ProgressSampleSeederTest
  (nạp một lần, giữ dữ liệu đang có, bỏ qua tài khoản thật). DB test trong bộ nhớ riêng.
  Không đổi schema/version, dependency hoặc API server.

### 3.9 Thống nhất Chat / Practice với XP và Room (B/C/D)

- `GamificationTransactions` là thành phần nội bộ tầng Repository, dùng chung cho Chat và
  GamificationRepositoryImpl: chống trùng, đọc mốc level từ cấu hình, cập nhật streak, mở thưởng,
  ghi ledger/profile/reward + Outbox. Caller giữ transaction và hẹn sync sau commit.
  Không thêm quan hệ Repository gọi Repository; public addXp/hasXpToday/settleAttemptXp giữ nguyên.
- Chat vẫn lưu tin nhắn AI, trạng thái COMPLETED, summary và XP **cùng transaction** theo 06 Mục 9.2.
  UUID câu trả lời xác định từ UID câu hỏi; xử lý lại/đồng thời trả cùng tin nhắn, chỉ thưởng một lần.
  Lỗi XP/Outbox rollback cả câu trả lời. Lỗi hẹn backup sau commit giữ thành công và Outbox.
  GetAiAnswerUseCase đánh dấu FAILED khi lưu lỗi để thử lại; caller cũ không đổi ngược câu đã COMPLETED.
  Không thưởng thêm khi improve.
- `PracticePlayViewModel` dùng GetQuiz/StartQuiz/AnswerQuestion/SubmitQuiz/ObserveAttempt của C.
  Giao diện Practice hiện có của B đọc StateFlow từ dữ liệu Room, chấm bằng QuizGrader của C;
  lưu từng đáp án, bắt đầu cùng quiz đồng thời chỉ có một lượt dở. Đã DONE thì không sửa đáp án.
  Fragment không tự chấm điểm hoặc cộng XP. Mỗi thao tác lưu/nộp đang chạy chặn thao tác trùng.
- Giữ attemptId/vị trí trong SavedStateHandle; mở lại tiếp tục lượt dở. Khôi phục màn kết quả
  không tạo retake mới hoặc cộng lại XP; nút Làm lại mới tạo lượt kế tiếp.
  Luật XP: lượt đầu Practice 5 × câu đúng; làm lại +2 tối đa một lần/quiz/ngày Việt Nam.
- Màn kết quả chỉ hiển thị XP đã chốt trong attempt; null hiện chờ cộng + nút thử lại,
  0 hiện không nhận thêm XP. Điểm/đáp án đã lưu vẫn giữ khi XP lỗi.
  Bỏ đường `savePracticeResultXp(quizId, xpDựKiến)` khỏi IChatRepository/UseCase/ViewModel
  để không bỏ qua attempt, giới hạn retake và transaction của D.
  Không còn thông báo đã đồng bộ giả hay server chấm lại; điểm được chấm và lưu trên máy.
- Progress tự nhận các lượt DONE/đáp án Practice từ Room, không cần truy vấn riêng cho giao diện B.
  Giữ quy tắc độ chính xác lượt đầu, thời gian làm lại và khoảng ngày ở Mục 3.5.
- Test mới: ChatGamificationIntegrationTest (config level, streak, mở thưởng, xử lý trùng/đồng thời,
  rollback, thử lại, trạng thái câu hỏi và lỗi hẹn backup); PracticeRoomIntegrationTest
  (lưu/tiếp tục/nộp bài, XP thực, giới hạn retake, thống kê, tạo lại ViewModel và XP chờ chốt).
  Không gọi AI/mạng, không sửa DB demo; chạy cùng test Room ở Mục 3.2.
- Không đổi bảng/cột/version DB hoặc thêm dependency. Những bài Practice cũ chỉ giữ trong RAM
  trước bản sửa không có đủ dữ liệu để khôi phục đáp án/thời gian vào thống kê.
  Nhận xét AI xem Mục 3.11; danh mục thưởng mặc định cho mọi tài khoản xem Mục 3.12.
  Áp dụng avatar/theme đã nhận và phạm vi preference theme cục bộ xem Mục 3.7.

### 3.10 History tương thích dữ liệu B và prototype (D)

- Đối chiếu `document/prototype/index.html#m-history`: appbar Lịch sử & Thư viện,
  tìm kiếm, ba tab Tất cả / Đã đánh dấu / Theo môn, chip môn, danh sách gọn và lưới môn.
  Dùng bảng màu sáng/tối của prototype; giữ BottomNav chung do A quản lý.
- `GetHistoryLibraryUseCase` nhóm hội thoại từ Room, chỉ hiện môn có dữ liệu;
  hỗ trợ 11 mã phổ thông, OTHER, môn chuyên ngành do B lưu và nhóm chưa xác định.
  Chọn ô môn chuyển sang danh sách đã lọc; giữ từ khóa, tab, bộ lọc trong SavedStateHandle.
  Bộ lọc rỗng trên UI là nhóm chưa có môn; null là Tất cả, không đổi hợp đồng SearchHistoryUseCase.
- `HistoryItemDto` thêm messageCount và hasBookmark có giá trị mặc định để tương thích caller cũ.
  messageCount là toàn bộ tin nhắn; questionCount giữ nguyên ý nghĩa chỉ câu hỏi user.
  Tab Đã đánh dấu lấy hội thoại có ít nhất một tin AI bookmark, không dùng is_favorite.
  Bookmark thay đổi trong Chat/Review thì danh sách và biểu tượng tự cập nhật từ Room.
- Summary chỉ gỡ vector/cờ khóa tên ở đầu khi trả DTO bằng `ConversationSummaryText`;
  Chat dùng cùng hàm giải đóng gói. Giữ nguyên raw summary trong DB, không làm hỏng cache/khóa tên.
  Metadata thiếu dấu đóng trả phần hiển thị rỗng. Danh sách gọn theo prototype không hiện summary thô.
- Tìm theo tiêu đề đã đổi hoặc nội dung tin nhắn; vẫn escape %, _ và dấu gạch chéo ngược.
  Tất cả số hội thoại/tin đều đọc từ Room. Tab Theo môn chưa hiện số game vì bảng games
  chưa có môn cho STANDARD/EXAM; không lấy số mẫu của prototype làm số liệu thật.
- Chọn hội thoại History mở Chat của B. Nút bookmark góc trên giữ luồng ôn của D;
  chỉ xác nhận hoàn tất ôn mới cộng +2 XP. Gợi ý chủ đề F20 vẫn có ở Home.
- Fixture Progress nay đánh dấu câu đã có trả lời mẫu là COMPLETED. Bản cài cũ tự sửa đúng cặp tin
  mẫu được nhận diện theo marker/thời điểm/nội dung; giữ câu chờ do user tạo, XP, điểm và Outbox.
  ProgressSampleSeederTest kiểm tra nạp mới và sửa lại dữ liệu demo cũ mà không nhân đôi.
- Test: ConversationSummaryTextTest và HistoryLibraryIntegrationTest (summary B thật, không ghi đè raw,
  tiêu đề/ký tự đặc biệt, messageCount/bookmark, môn chuyên ngành/chưa xác định, ba tab,
  khôi phục ViewModel và cập nhật Room). Không thay bảng/cột/version hay thêm dependency.

### 3.11 Nhận xét tiến độ AI — F32 (D, điểm giao B/C)

- `GetInsightsUseCase` đọc snapshot mới từ IProgressRepository theo Tuần/Tháng/Tất cả;
  `ProgressWindow.forPeriod` là phép tính kỳ dùng chung với GetProgressSummaryUseCase.
  Không có dữ liệu hoặc offline thì trả lỗi trước khi gọi IAiRepository.insight của B.
  UseCase không gọi UseCase khác, không đọc DAO và không sửa XP/bài làm.
- Prompt chỉ chứa số tổng hợp, tối đa 10 nhóm môn và 31 ngày hoạt động gần nhất (tổng kỳ vẫn đầy đủ).
  Ghi rõ: độ chính xác chỉ lượt DONE đầu tiên, chưa có đáp án là chưa đo được;
  thời gian làm lại quiz và thời gian nội dung câu trả lời cũ nhìn thấy là hai trường độc lập.
  F31 chỉ đo từ bản hỗ trợ bộ đo; không suy ra thời gian cũ hay mức độ hiểu bài.
  Có XP và số tổng hợp kỳ lịch trước khi đủ dữ liệu (Mục 3.16); kỳ hiện tại vẫn đang diễn ra.
  Chưa có độ chính xác theo chủ đề/môn trong prompt, không suy diễn lỗi theo chủ đề hay so sánh F31.
  Không gửi nội dung câu hỏi/đáp án, email hoặc user_uid.
- `AiRepositoryImpl.insight` kiểm đầu vào, hạn mức, giải JSON và giữ luồng log/Outbox của B.
  Insight dùng chung `quota.chat_per_day` với chat/enhance; lượt insight thành công được tính trong
  getChatQuotaStatus. Lượt lỗi không tính quota, không thêm khóa cấu hình hay bảng mới.
  JSON thiếu tổng quan được coi là lỗi để gateway thử nhà cung cấp kế tiếp.
- ProgressViewModel chỉ gọi AI khi bấm nút, chặn nhấn liên tiếp. Đổi kỳ hủy yêu cầu cũ;
  phản hồi muộn không được gán vào kỳ mới. Lỗi AI chỉ nằm trong thẻ nhận xét, số liệu Room vẫn xem được.
- `ProgressInsight` gắn kỳ, mốc thời gian và fingerprint số liệu. Dữ liệu thay đổi thì nhận xét cũ
  có nhãn cần cập nhật; không tự gọi AI lại. Không hiển thị nhận xét của kỳ/mốc khác.
  Mục 3.17 bổ sung cache Room mã hóa theo tài khoản và ba bộ lọc, dùng được sau phiên app mới.
  DI thật đọc cache từ Room; không khôi phục nhận xét không có owner từ SavedStateHandle cũ.
  Lỗi lưu vẫn giữ phản hồi đang xem và có Thử lưu lại không gọi AI lần nữa.
- Thẻ `view_progress_insights.xml` theo prototype m-progress: nền teal_soft, icon AI trên surface,
  thời điểm cập nhật, tổng quan/điểm mạnh/cần củng cố/gợi ý; có tải, lỗi và thử lại.
  Chưa tạo nhận xét thì chỉ có lời mời tạo; không dùng nội dung mẫu làm nhận xét thật.
- CTA **Tạo bài ôn theo gợi ý** chuyển sang GameListFragment của C với
  `NavArgs.SUGGESTED_GAME_TOPIC`, mở form CreateGameDialog một lần, điền gợi ý đầu tiên từ
  weakAreas/recommendations. Người dùng sửa và bấm xác nhận mới tạo game; giữ bản nháp khi xoay máy.
- Test mới: GetInsightsUseCaseTest (kỳ, payload/cách đo, thiếu dữ liệu, offline, lỗi, cancellation,
  giới hạn lịch sử dài); ProgressInsightsViewModelTest (chỉ gọi theo nút, chống trùng, đổi kỳ,
  phản hồi muộn, khôi phục, nhận xét cũ, thử lại); ProgressInsightQuotaTest (Room thật,
  quota chung, bỏ qua lỗi/ngày cũ, chặn trước mạng và lấy thống kê thực).
  DB test trong bộ nhớ, fake AI chỉ ở test; không gọi mạng trong test tự động.

### 3.12 Danh mục thưởng mặc định cho mọi tài khoản (D)

- Giai đoạn app độc lập (09 Mục 4.2) dùng `data/local/seed/DefaultRewardCatalog.kt`:
  5 phần thưởng ở cấp 2–6, giữ rewardId/rewardValue của bản demo đã phát hành.
  Đây là cấu hình sản phẩm dùng cả debug/release, không tạo hồ sơ, XP hay trạng thái đã nhận giả.
  FakeDataSeeder dùng chung danh mục; dữ liệu người dùng mẫu vẫn chỉ nằm trong src/debug.
- Bộ 5 thưởng theo cấp chỉ nạp khi **toàn bộ level_rewards trống**. Danh mục một phần/custom không bị ghi đè.
  Riêng nâng cấp bộ mặc định để thêm F36 có kiểm tra ID/type/value/level ở Mục 3.14.
  Không đổi UID, trạng thái, thời điểm hoặc row_version thưởng đã mở/nhận.
  Huy hiệu Chăm chỉ vẫn theo cấp 4; huy hiệu chuỗi 7 ngày có mã và quy tắc riêng. Nội dung catalog cũ được giữ.
- `observeRewards`/`observeUserRewards` chuẩn bị danh mục và đối chiếu thưởng còn thiếu theo
  SUM(xp_ledger) + xp.level_thresholds trong transaction, không tin level cache ở profile.
  Có hồ sơ sau khi bắt đầu collect, ledger/config/danh mục thay đổi đều được Flow theo dõi.
  Đã đủ cấp không cần nhận thêm XP mới được mở thưởng. Chưa có profile trả danh sách rỗng;
  lỗi Room truyền về UI để thử lại, không giả thành danh mục rỗng.
- `RewardCatalogTransactions` dùng chung trong luồng đọc/mở thưởng, nhận trực tiếp và cộng XP.
  Mở thưởng chỉ thêm user_level_rewards chưa có + Outbox user_reward trong cùng transaction;
  hẹn backup sau commit. Nhận trực tiếp khi đủ XP vẫn hoạt động trước lần mở màn phần thưởng.
  Nhận lại trả kết quả cũ; không cộng XP hoặc thay profile. addXp với 0 XP/bản ghi trùng giữ hành vi cũ.
- Giữ UI Còn khóa / Được nhận / Đã nhận và điều hướng Home/Progress hiện có.
  Áp dụng avatar/theme đã nhận xem Mục 3.7. Không đổi schema/version/dependency.
- `RewardCatalogIntegrationTest` có 16 tình huống dùng Room in-memory với hồ sơ thường,
  không chạy fake seeder hay gọi Supabase: nạp lần đầu, không nạp trùng/ghi đè cấu hình,
  giữ thưởng đã nhận, khôi phục thưởng thiếu, profile/config/danh mục thay đổi,
  rollback khi catalog/Outbox lỗi, thao tác đồng thời, nhận trực tiếp, cộng XP,
  đổi tài khoản và lỗi hẹn backup. Chạy cùng test Room tại Mục 3.2.
- Khi triển khai GET /config ở giai đoạn server: cấu hình server thắng theo 06;
  cần chốt cách phân biệt chưa tải danh mục với danh mục rỗng có chủ đích trước khi nối đồng bộ.

### 3.13 Rà UI phần D theo prototype (giai đoạn 1)

- Home đối chiếu m-home: lời chào/tên hồ sơ và avatar đã chọn (mặc định là chữ), thẻ XP teal với thanh Sun,
  streak trong thẻ, ô hỏi nhanh, lối tắt icon, thẻ gợi ý nền Sun và danh sách Tiếp tục học.
  Tên hồ sơ đọc qua GetProfileUseCase, ba hội thoại mới nhất qua SearchHistoryUseCase;
  ViewModel chỉ gọi UseCase. Hội thoại gần đây mở Chat, Xem chủ đề mở màn đọc ôn.
  Tạo bài ôn chỉ điền chủ đề vào form C, người dùng xác nhận mới gọi AI.
  Lối tắt Chụp đề bài và nút camera cạnh ô hỏi mở luồng camera sẵn có của Chat, chưa tự gửi AI.
  Hai thanh hạn mức hôm nay đọc ai_usage_logs thành công, cùng nhóm feature với cổng quota của B:
  chat/enhance/insight và game/practice. Giới hạn đọc qua IConfigRepository; đổi ngày theo giờ Việt Nam.
  Có lỗi đọc thì hiện thử lại, không giả là chưa dùng lượt nào.
- History giữ bố cục m-history đã có: tìm kiếm, ba tab, chip môn, danh sách gọn/lưới môn.
  Bookmark có số câu đã lưu, tiêu đề hội thoại/môn thật và trích đoạn tối đa bốn dòng;
  mở đọc ôn vẫn hiển thị đầy đủ Markdown. Áp dụng toolbar/card/chữ cùng palette prototype.
  Hàng đầu của thẻ có icon môn, ngày và nhãn +2 XP/Đã ôn hôm nay, nút đánh dấu gọn.
  ObserveBookmarkReviewStatusUseCase chỉ đọc ledger cho các hội thoại có bookmark, không cộng XP.
  Nhãn cập nhật khi ôn xong và khi qua 00:00 Việt Nam, kể cả XP/level/streak không thay đổi;
  thiếu hồ sơ hoặc đọc lỗi thì ẩn nhãn thay vì giả trạng thái còn XP.
  HistoryUseCasesTest bổ sung 8 tình huống cho UID, chống đọc lặp, ngày mới, dữ liệu đổi và lỗi/cancellation.
- Progress đối chiếu m-progress: appbar gọn, bộ chọn kỳ dạng tab, lưới 2×2,
  các ô cùng hàng giãn theo nội dung để không mất chỉ số khi chữ lớn;
  biểu đồ và thống kê môn trong card. Dữ liệu hiện có gồm câu hỏi, độ chính xác lượt đầu,
  thời gian làm lại quiz và số lượt hoàn tất; không thay số lượt hoàn tất bằng XP mẫu.
  Biểu đồ tuần dùng T2–CN, ngày hôm nay màu coral; số liệu biểu đồ có mô tả TalkBack.
  Thẻ nhận xét AI vẫn chỉ gọi theo nút bấm, giữ loading/error/retry.
  Card Độ chính xác theo dạng câu gồm trắc nghiệm/điền trống/trả lời ngắn, lấy đúng lượt DONE đầu tiên
  toàn lịch sử rồi mới lọc kỳ; dạng chưa có đáp án hiện dấu —. Card cuối trang mở Cấp độ & phần thưởng.
- Reward đối chiếu m-level: thẻ XP teal, bảng Cách nhận XP, ba nhóm Avatar & khung/Giao diện/Huy hiệu,
  lưới ba cột (hai cột khi chữ lớn/màn hẹp), ảnh minh họa vector/swatch và dấu khóa.
  Giữ nguyên rewardId, cấp, trạng thái Room và thao tác nhận; không sửa danh mục/XP đã lưu.
  Mức XP màn/Exam trong bảng được ghi rõ là mặc định; kết quả bài vẫn là số XP thực.
  Header/section chiếm cả hàng và cùng cuộn với các thẻ; mô tả đầy đủ có qua TalkBack.
- Resource riêng: styles_part_d.xml, strings_part_d.xml, bg_d_xp/bg_d_avatar và icon vector.
  Theme mặc định giữ palette sáng/tối sẵn có. Phần áp dụng theme ở Mục 3.7 nối màu Material/XML/Kotlin
  qua attr nhưng không đổi bố cục/nghiệp vụ của A/B/C, dependency, schema hoặc phiên bản DB.
- Phạm vi 09 vẫn áp dụng: ẩn thông báo/xếp hạng/đồng bộ. Avatar/theme đã có Dùng/Đang dùng (Mục 3.7);
  XP theo kỳ và so sánh kỳ trước ở Mục 3.16. Không chép số liệu hoặc huy hiệu mẫu của HTML vào Room.
  F31 bổ sung thời gian đọc lại riêng ở Mục 3.15; F35 áp dụng theme ở phạm vi cục bộ giai đoạn 1.
- Kiểm tra bản UI ngày 17/11/2026: assembleDebug và testDebugUnitTest thành công;
  cài cập nhật lên OPPO CPH2531, kiểm tra Home, History, Bookmark/đọc ôn, Progress và Reward.
  Đã sửa lỗi co chiều cao bốn ô thống kê trên thiết bị. Không bấm cộng XP/nhận thưởng/tạo nhận xét AI
  trong lượt kiểm tra giao diện trước; XP lúc đó là 119.
- Bổ sung Home/Progress: assembleDebug, toàn bộ testDebugUnitTest và assembleDebugAndroidTest thành công.
  Chạy riêng OverviewStatisticsTest trên OPPO thành công (3 test Room trong bộ nhớ);
  GetHomeUsageUseCaseTest có 3 test mốc ngày Việt Nam và lỗi đọc.
  Đã xem hai thanh hạn mức, mở camera từ Home, xem ba dạng câu và mở Reward từ card cuối Progress.
  Không chụp/gửi ảnh cho AI hoặc gọi nhận xét AI trong lượt kiểm tra.
  Lưu ý: bộ chạy connectedDebugAndroidTest đã dọn APK sau test; cài lại debug khiến app nạp lại
  dữ liệu demo mặc định 117 XP, lượt ôn thêm 2 XP trước đó không còn. Không cộng XP bù bằng dữ liệu giả.

### 3.14 Huy hiệu thành tích F36 (D)

Điều kiện chi tiết và hợp đồng dữ liệu:
[`Part_D_Huy_Hieu_Thanh_Tich.md`](../document/project_structure/Part_D_Huy_Hieu_Thanh_Tich.md).

- Sáu huy hiệu theo prototype: Chuỗi 7 ngày, 100 câu hỏi, Điểm tuyệt đối, Bậc thầy Toán,
  Cú đêm và Nhà thám hiểm. Ba mốc bổ sung đã được Ngọc chốt: 10 bài Toán ≥80%, XP lúc
  22:00–trước 05:00 VN và 5 môn hỏi AI thành công. Không dùng cấp/total_xp để trao sáu huy hiệu này.
- AchievementRepositoryImpl đọc Room qua query khối D, tự ghi claimed + Outbox user_reward nguyên tử;
  MainViewModel theo dõi qua GetAchievementsUseCase trong phiên app. Chỉ trao một lần, không cộng XP,
  không sửa profile/điểm/đáp án. Đã ghi nhận thì giữ dù nguồn bị xóa hoặc streak đứt.
- Giữ huy hiệu Chăm chỉ theo cấp 4 đã có. Danh mục mặc định thêm 6 mã/ID 3601–3606 bằng nâng cấp dữ liệu
  có kiểm tra bộ mặc định; catalog custom/một phần/xung đột ID không bị ghi đè hay tự bổ sung.
  Mặc định UI có 7 huy hiệu (1 cũ + 6 mới), số đã đạt/tiến độ lấy từ Room.
- Luồng mở thưởng theo cấp và claimReward bỏ qua sáu mã F36 chưa đạt; badge đã claimed giữ nguyên.
  GetRewardsUseCase và GetAchievementsUseCase tách dữ liệu để RewardAdapter không hiển thị trùng.
  Thẻ có Đã đạt/Chưa đạt và tiến độ; chạm thẻ để xem đầy đủ điều kiện/thời điểm ghi nhận.
- 100 câu hỏi dùng UID câu trả lời có ledger CHAT dương; Explorer cần liên kết câu trả lời với môn.
  Điểm tuyệt đối cần đủ câu và đúng 100%; Toán đếm quiz PRACTICE khác nhau, đúng ≥80% tổng câu
  (bỏ trống tính sai), không đoán môn STANDARD/EXAM từ topic. Hai huy hiệu làm bài cho phép làm lại,
  không đổi quy tắc độ chính xác lượt đầu của Progress. Cú đêm/chuỗi tính giờ Việt Nam.
- Không thêm schema/version/dependency/API. Dữ liệu test chỉ ở src/test và src/androidTest;
  fixture Kotlin nạp qua DAO vào DB riêng, không chèn thành tích giả cho user trong src/main.
  Test gồm AchievementTest, GetAchievementsUseCaseTest, AchievementRepositoryTest,
  AchievementAdapterTest và kiểm tra không trùng trong RewardUseCasesTest.
- Sync server vẫn ở giai đoạn sau. Trước khi bật push user_reward, A/Hieu cần đồng bộ catalog ID/value F36
  theo hợp đồng đã ghi trong tài liệu. Không tự gọi server trong luồng này.
- Xác minh ngày 17/11/2026: assembleDebug, testDebugUnitTest và assembleDebugAndroidTest thành công;
  80 bài kiểm thử thiết bị (F36 và hồi quy XP/reward/avatar/theme) đạt trên OPPO CPH2531.
  Kiểm tra giao diện thấy Huy hiệu 2/7, Điểm tuyệt đối/Cú đêm đã đạt, các thẻ còn lại có tiến độ thật;
  mở/đóng chi tiết Cú đêm hoạt động. Home giữ 117 XP, cấp 2; không cộng XP hoặc nhận thưởng thủ công.

### 3.15 Thời gian đọc lại câu trả lời — F31 (D)

Hợp đồng, thay đổi DB và kiểm thử: [Part_D_Thoi_Gian_On_Tap_F31.md](../document/project_structure/Part_D_Thoi_Gian_On_Tap_F31.md).

- Đo nội dung AI đã lưu trước lúc mở Chat/màn ôn Bookmark, thực sự nhìn thấy khi màn RESUMED và có focus.
  Không tính preview, chờ AI, modal, chạy nền hoặc tắt màn hình. Không tự cộng XP khi đọc.
- Dùng elapsedRealtime; sample mỗi giây, flush khoảng 5 giây và khi rời màn. Khoảng treo/đổi đồng hồ bị bỏ.
  Ghi bằng scope ứng dụng, UUID checkpoint chống lặp; lỗi lưu báo và thử lại.
  Kill app có thể mất phần chưa flush/backlog chưa ghi, không cộng bù bằng thời gian chạy nền.
- Bổ sung answer_review_intervals chỉ ở app; AppDatabase version 5→6, MIGRATION_5_6 giữ 17 bảng cũ.
  Không nhét số liệu vào app_settings hay đổi bảng B/C; không có API/Outbox server cho bảng này.
  Theo xác nhận của Ngọc trong phiên bàn giao, Hieu đã duyệt migration F31 5→6 trước khi push; PR tích hợp vẫn chờ Lead review/merge.
- Progress đọc Room theo user, hợp khoảng chồng, cắt phần giao kỳ và chia ngày Việt Nam.
  answerReviewTimeMillis là F31; reviewTimeMillis tiếp tục là làm lại quiz D11.
  Chỉ có dữ liệu đọc từ khi cập nhật bản F31, không seed số đọc giả.
- Test timer thuần, repository Room và migration SQLCipher dùng DB riêng.
  Schema 5 chỉ được đóng gói trong test APK để tái tạo dữ liệu cũ; không thêm dependency.
- Xác minh 17/11/2026: assembleDebug, testDebugUnitTest, assembleDebugAndroidTest đạt.
  OPPO CPH2531: 1 test migration SQLCipher và 96 test F31/hồi quy đều đạt.
  App giữ 117 XP/cấp 2 và các dữ liệu cũ; đọc lại Chat tăng từ 0 lên 28 giây,
  ôn Bookmark rồi khởi động lại vẫn giữ khoảng 1 phút. Tuần/Tháng/Tất cả hiển thị được;
  thời gian làm lại bài vẫn 18 phút. Không bấm nhận XP ôn tập, không gọi AI để kiểm tra.

### 3.16 XP theo kỳ và so sánh với kỳ trước (D)

Chi tiết: [Part_D_XP_Theo_Ky_Va_So_Sanh.md](../document/project_structure/Part_D_XP_Theo_Ky_Va_So_Sanh.md).

- Home có XP tuần trong XpStatusDto.weeklyXp; Progress có totalXp theo Tuần/Tháng/Tất cả.
  Query SUM xp_ledger theo [from, until), không dùng XP dự kiến hoặc cache users.total_xp.
- ProgressRepositoryImpl đọc current/baseline trong cùng transaction, theo dõi thêm xp_ledger.
  Kỳ trước là tuần/tháng lịch liền kề theo giờ Việt Nam; UI ghi rõ kỳ hiện tại còn đang diễn ra.
- Câu hỏi/XP so sánh bằng số tuyệt đối, độ chính xác bằng điểm phần trăm và cần đáp án ở hai kỳ.
  Kỳ trước không có hoạt động hiện Chưa có dữ liệu kỳ trước; Tất cả không so sánh.
  Kỳ này trống nhưng kỳ trước có thì hiện 0 cùng mức giảm; chỉ bật nhận xét AI khi kỳ này có dữ liệu.
  Chưa so sánh thời gian đọc F31 vì chưa có mốc phủ dữ liệu đáng tin cậy.
- Home giữ streak/kỷ lục và thêm pill XP tuần. Progress có ô XP thay vị trí số lượt hoàn tất;
  lượt hoàn tất vẫn ở dòng phụ. Màu delta đi qua ThemeColors, giữ bố cục/màu prototype.
- Nhận xét AI đọc cùng snapshot hai kỳ, chỉ thêm số tổng hợp; fingerprint gồm cả baseline.
  Không tự gọi AI khi Room cập nhật. Kiểm thử dùng fake provider, không gửi dữ liệu demo ra ngoài.
- Chỉ thêm query/DTO/nghiệp vụ/UI/test; không đổi bảng, index, version DB 6 hoặc thêm dependency.
- Xác minh 18/11/2026: assembleDebug, testDebugUnitTest và assembleDebugAndroidTest đạt;
  OPPO CPH2531: OK (111 tests), gồm kỳ/XP/Home và hồi quy F31/migration/XP/huy hiệu/theme.
  Home/Progress cùng 52 XP tuần; Progress Tháng/Tất cả 117 XP, tổng XP hồ sơ vẫn 117.
  Tuần hiện 9 câu (tăng 6), độ chính xác 25% (giảm 46,4 điểm %), XP giảm 13 so với tuần trước.
  Tất cả ẩn delta, giữ thời gian đọc khoảng 1 phút và làm lại bài 18 phút. Không gọi AI thật hoặc cộng XP demo.

### 3.17 F32 — cache nhận xét bền vững và kiểm chứng gateway (D/B)

Hợp đồng: [Part_D_Nhan_Xet_AI_F32.md](../document/project_structure/Part_D_Nhan_Xet_AI_F32.md).

- ProgressInsightRepositoryImpl lưu tối đa một nhận xét mới nhất cho WEEK/MONTH/ALL theo user_uid,
  chỉ hiển thị khi mốc kỳ khớp. Nội dung/fingerprint được kiểm tra; tài khoản khác không đọc/ghi nhầm.
- Cache nằm trong SQLCipher, mở phiên app mới đọc offline không tự gọi AI. Số liệu đổi thì nhắc cập nhật.
  Lỗi đọc có Thử tải lại; lỗi lưu vẫn hiện phản hồi cùng cảnh báo và Thử lưu lại không tiêu thêm lượt AI.
- Thêm progress_insight_cache chỉ ở app, version 6→7, MIGRATION_6_7 cộng thêm bảng/index.
  FK users ON DELETE CASCADE, unique(user_uid, period), unique(uid). Không tạo Outbox/API cache.
  Theo xác nhận của Ngọc trong phiên bàn giao, Hieu đã duyệt migration F32 6→7 trước khi push; PR tích hợp vẫn chờ Lead review/merge.
- GetInsightsUseCase kiểm owner trước gọi AI và khi lưu. DI ViewModel thật luôn có cache qua UseCase;
  constructor điều phối cũ chỉ giữ cho test cũ. Không đổi nguyên tắc ViewModel chỉ gọi UseCase.
- Chỉnh điểm giao B: log/Outbox AI đã commit thì lỗi hẹn SyncScheduler không làm mất kết quả AI;
  cancellation vẫn truyền. Không gọi lại gateway để khắc phục lỗi backup.
- ProgressInsightCacheTest/PersistentViewModelTest/MigrationTest dùng DB riêng. LiveTest phải bật riêng
  bằng f32_live=true; chỉ gửi số liệu tự tạo trong in-memory DB, không đọc AppDatabase.NAME,
  không in khóa hoặc nội dung phản hồi. Bản test thường không gọi AI thật.
- Xác minh 18/11/2026: assembleDebug, testDebugUnitTest và assembleDebugAndroidTest đạt;
  OPPO CPH2531: **OK (122 tests)**, gồm 11 test cache/VM/migration mới và các test hồi quy.
  Migration SQLCipher và mở lại cache đạt; Home giữ 117 XP/cấp 2, XP tuần vẫn 52.
  Thẻ nhận xét trống hiển thị đúng, không tự gọi AI hoặc tạo nội dung mẫu.
  LiveTest gọi riêng bị **skip vì chưa cấu hình AI debug**; OK (1 test) không phải gateway đã đạt.
  Cần cấu hình riêng theo B và chạy lại để xác minh phản hồi thật; chưa coi F32 đã kiểm chứng đầy đủ.
- Chạy live test bằng bản debug riêng `-Pf32Verification=true` → package
  `com.aistudymentor.f32check`, đăng nhập giả, giữ dữ liệu app chính.
  Không bật cùng `-Pf35Verification=true` vì bản F35 chủ động bỏ khóa AI.
  Cấu hình tại `App_Ai_Study_Mentor/local.properties`: ít nhất một biến
  `DEEPSEEK_KEY_MAIN`, `DEEPSEEK_KEY_CONTENT` hoặc `OPENAI_API_KEY` có giá trị và file đã được lưu.
  Gradle chỉ in đường dẫn/file có tồn tại/khóa có giá trị hay không; thiếu khóa dừng với F32_CONFIG_MISSING.
- ProgressInsightLiveTest mặc định vẫn không gọi mạng. Khi bật `f32_live=true`, test yêu cầu
  đúng package F32 và khóa có giá trị; thiếu điều kiện là lỗi, không skip để tạo kết quả đạt giả.
  Chỉ coi đã qua gateway khi có F32_LIVE_SUCCESS cùng kiểm tra cache/quota/XP.
  Lệnh chạy và checklist ở tài liệu F32, mục 6.

### 3.18 Xem ảnh/PDF trong History và Ôn tập (D/B)

Chi tiết: [Part_D_Tep_Dinh_Kem_History.md](../document/project_structure/Part_D_Tep_Dinh_Kem_History.md).

- History mở Chat có thể chạm ảnh/thẻ PDF; màn đọc lại của D có ảnh thu nhỏ và thẻ tệp.
  Dùng chung HistoryAttachmentDialog: phóng/kéo ảnh, chuyển trang PDF, giữ trang qua tạo lại VM,
  lỗi có Thử mở lại. Bộ đo F31 dừng khi cửa sổ trình xem che câu trả lời.
- ViewModel → ReadHistoryAttachmentUseCase → IHistoryAttachmentRepository. Chỉ đọc message còn trong Room
  và tệp files/attachments của app, không mở URL/Storage/content provider để tải lại.
  Không cần ứng dụng PDF ngoài hoặc quyền bộ nhớ. Tệp mất/hỏng/khóa có thông báo rõ.
- Giải mã/render trên IO, ảnh có downsample/EXIF, PDF một trang/lần; đóng tài nguyên sau đọc.
  Không đổi schema/version/dependency, không ghi XP/Outbox/bookmark.
  Tên gốc chưa được B lưu trong DB, nên hiển thị tên tệp thực trên máy.
- HistoryAttachmentSampleSeeder tự nạp một lần cho FakeAccount ở debug: hội thoại
  **[Mẫu] Xem ảnh và PDF khi ôn tập**, ảnh, PDF hai trang và tệp cố ý thiếu.
  Không clear/gỡ app, không gọi AI hoặc cộng XP. Fixture tăng 3 câu hỏi toàn lịch sử demo,
  thời gian câu hỏi lùi 21 ngày; không áp dụng cho tài khoản thật.
- Xác minh 18/11/2026: assembleDebug, testDebugUnitTest, assembleDebugAndroidTest đạt;
  OPPO CPH2531 **OK (140 tests)** gồm 18 test mới và hồi quy phần D.
  Đã kiểm tra mở PDF từ Chat, ảnh/phóng to/PDF hai trang/lỗi tệp mất trong Ôn tập,
  Back giữ vị trí cũ. Đã sửa và kiểm thử lỗi import cấu hình ảnh lỗi Coil 3 ở ô Chat.
  Profile demo giữ 117 XP/cấp 2, XP tuần 52; không gọi AI hoặc bấm cộng XP.

### 3.19 Nhãn XP Chat từ ledger thực — F33 (D/B)

- Thẻ câu trả lời giữ kiểu nhãn Sun của prototype nhưng bỏ chữ +5 XP ghi cứng.
  Chỉ hiện +n XP khi có ledger CHAT dương cho đúng UID câu trả lời AI trong hội thoại.
  Không có ledger, không có profile hoặc lỗi đọc thì ẩn cả nhãn/icon; không đoán XP từ nội dung,
  trạng thái COMPLETED, thời gian tạo hoặc AppConstants.Xp.CHAT.
- IChatXpRepository là điểm đọc bổ sung do GamificationRepositoryImpl hiện thực,
  không thay chữ ký IGamificationRepository/IChatRepository của B/C hoặc thêm cột MessageEntity.
  Query khối D trong GamificationDao gộp XP theo UID, không phân biệt hoa/thường và không lọc theo ngày.
  Không ghi XP/profile/Outbox, đổi quota hoặc gọi AI.
- ChatViewModel → ObserveChatXpUseCase → repository; đổi hội thoại hủy subscription cũ,
  Fragment collect theo lifecycle. Lỗi đọc chỉ ẩn nhãn, không chặn Chat; cancellation được truyền.
  Adapter cập nhật nhãn bằng payload riêng, không bind lại lời giải/hiệu ứng.
  Khi tái dùng hàng cho câu không có XP, xóa chữ và ẩn cả nhãn.
- Test mới: ObserveChatXpUseCaseTest (3 unit), ChatXpReadIntegrationTest (3 Room),
  ChatXpBadgeBindingTest (3 binding UI). Gồm UID/nguồn/ngày, dữ liệu mẫu không có XP,
  cập nhật Flow, rollback/thử lại, cải thiện câu trả lời và đối chiếu Home/Progress.
- Xác minh 18/11/2026: build thường và bản kiểm tra riêng đều thành công, toàn bộ unit test đạt;
  OPPO CPH2531 **OK (197 tests)** trong 30 lớp hồi quy phần D, không chọn LiveTest gọi AI thật.
  UI câu Thì hiện tại hoàn thành có +5 XP; Ôn tập mẫu tiến độ 4 không hiện XP.
  Home/Progress vẫn 2.000 XP của bản thử f35check, xem Chat chỉ tăng bộ đo đọc F31.
  Không cài đè app chính, không nhận XP/đặt câu hỏi AI để thử.
- Nhãn XP Chat không đổi schema/version/dependency; được đóng gói cùng phần D trên nhánh `feature/d-overview-v5`.
  Phạm vi, migration và nghiệm thu chung: [PULL REQUEST REPORT phần D](../document/commit_reports/Part_D_Overview_V5.md).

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

**17 bảng gốc** do Hieu tạo sẵn theo `06` Mục 6.1. B, C, D chỉ thêm query vào khối của mình.
Mở rộng F31 ở Mục 3.15 bổ sung bảng cục bộ thứ 18 và migration 5→6 vì chưa có nơi lưu khoảng đọc;
F32 ở Mục 3.17 thêm cache cục bộ thứ 19, migration 6→7; cả hai thay đổi schema/version
phải được Hieu review trước khi ghép/push. Những thay đổi bảng/cột khác
vẫn cần báo Hieu để quản lý `version` một chỗ, tránh xung đột.

| Người | Bảng (Entity) | Dao của mình |
|---|---|---|
| Hieu | `users` · `app_settings` · `outbox` · `feedback` | `ProfileDao` · `ConfigDao` · `OutboxDao` · `FeedbackDao` |
| B | `conversations` · `messages` · `conversation_summary` · `ai_usage_logs` | `ConversationDao` · `AiUsageDao` |
| C | `games` · `quizzes` · `questions` · `quiz_attempts` · `quiz_answers` | `GameDao` · `AttemptDao` |
| D | `xp_ledger` · `level_rewards` (Mục 3.12) · `user_level_rewards` · `answer_review_intervals` (F31, Mục 3.15) · `progress_insight_cache` (F32 chỉ app, Mục 3.17) | `GamificationDao` (+ khối D trong `ProfileDao`, `ConversationDao`, `GameDao`, `AttemptDao`) |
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

Bàn giao phần D ngày 20/11/2026: theo yêu cầu gộp của Lead và Ngọc, dùng một nhánh
`feature/d-overview-v5` và một PR chung thay thế 13 PR lẻ #21–#33. Nội dung gồm các chức năng
bổ sung và UI V5; Home đã bỏ hai lối tắt Dịch thuật/Máy tính theo yêu cầu mới.
Giữ nguyên quy ước commit, kiểm thử và PULL REQUEST REPORT bên dưới. Chỉ Lead được merge vào main.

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
6. **Điền PULL REQUEST REPORT** (mẫu 5.4) vào mô tả Pull Request. Thiếu report ⇒ không merge.

### 5.4 Mẫu PULL REQUEST REPORT

Chép nguyên mẫu dưới đây vào mô tả Pull Request rồi điền. Mục 3 (Database) chỉ ghi khi có thay đổi bảng / cột —
mọi thay đổi Database phải **báo Hieu** trước (để tăng `version` của `AppDatabase` một chỗ).

```markdown
# PULL REQUEST REPORT – FEATURE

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
