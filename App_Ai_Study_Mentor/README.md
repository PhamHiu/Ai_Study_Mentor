

# AI Study Mentor — App Android

App cho Student. Kiến trúc MVVM, **ghi Room trước, đồng bộ sau**. Tài liệu gốc:
`../document/project_structure/06_Cau_Truc_Android_MVVM.md` (kiến trúc) · `09_Phan_Cong_Android.md` (phân công).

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
Theo `06` Mục 6.1 (D11), `reviewTimeMillis` là thời gian **làm lại quiz**; hiện chưa đo thời gian đọc câu trả lời AI.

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
- Tab Lịch sử → **Đã đánh dấu** → mở hội thoại sẽ cuộn tới câu trả lời đã chọn.
  Các màn dùng ViewModel → UseCase → Repository, đủ loading/empty/error, có nút thử lại.
  Từ khóa/bộ lọc dùng SavedStateHandle; RecyclerView chờ dữ liệu trước khi khôi phục vị trí cuộn.
- `ConversationReviewFragment` trong `ui/history/` là màn đọc lại của D,
  không soạn tin nhắn / gọi AI / tạo Practice. ChatFragment của B mở từ Home hoặc danh sách History.
  Các UseCase đọc hỗ trợ cũng nằm trong `usecase/history/`.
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
- **Thời gian ôn (F31/D11):** hiện là tổng thời gian **làm lại quiz**, mỗi lượt lấy
  `max(completedAt - startedAt, 0)`. Chưa đo thời gian đọc câu trả lời AI.
  UI dùng nhãn **Thời gian làm lại bài**; muốn đo thời gian đọc cần chốt thiết kế riêng.
- Tổng lượt hoàn tất gồm mọi DONE có `completedAt`, kể cả làm lại/chưa chốt XP.
  Lọc `[from, until)`; biểu đồ ngày theo `Asia/Ho_Chi_Minh`. Quy ước này cũng áp dụng DTO theo ngày.
  `ProgressRepositoryImpl` và màn Progress đã áp dụng quy ước này (Mục 3.8).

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

**Điểm cần thống nhất với A để hoàn tất phần áp dụng của F35 (chưa triển khai):**

1. `reward_value` của avatar đang là mã tài nguyên (vd `avatar_owl`); thống nhất ánh xạ
   sang tài nguyên/URL và hợp đồng cập nhật `users.url_avt` qua IAccountRepository,
   tăng rowVersion + Outbox profile. Không ghi trực tiếp từ Fragment/Adapter.
2. Chốt nơi lưu theme đang chọn và phạm vi theo tài khoản; schema hiện chưa có lựa chọn theme.
   `app_settings` là cấu hình do server sở hữu, không tự dùng làm tùy chọn UI của user.
   Nếu cần đổi schema/API đồng bộ, báo Hieu trước theo quy trình hiện có.
3. Chỉ avatar/theme đã nhận mới được áp dụng; cần cập nhật đồng thời Home/Profile/theme toàn app,
   khôi phục lựa chọn sau khi mở lại và xử lý đổi tài khoản.
4. Hiện UI chỉ có Nhận/Đã nhận, không có nút Dùng/Đang dùng.
   F35 mới hoàn thành phần mở/nhận; chưa đánh dấu hoàn thành toàn bộ F35.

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
  Phần áp dụng avatar/theme vẫn cần thống nhất với A ở Mục 3.7.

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
  Ghi rõ: độ chính xác chỉ lượt DONE đầu tiên, chưa có đáp án là chưa đo được; thời gian là làm lại quiz.
  Chưa có so sánh kỳ trước/độ chính xác theo chủ đề/môn/dạng câu; không để AI khẳng định các số này.
  Không gửi nội dung câu hỏi/đáp án, email hoặc user_uid.
- `AiRepositoryImpl.insight` kiểm đầu vào, hạn mức, giải JSON và giữ luồng log/Outbox của B.
  Insight dùng chung `quota.chat_per_day` với chat/enhance; lượt insight thành công được tính trong
  getChatQuotaStatus. Lượt lỗi không tính quota, không thêm khóa cấu hình hay bảng mới.
  JSON thiếu tổng quan được coi là lỗi để gateway thử nhà cung cấp kế tiếp.
- ProgressViewModel chỉ gọi AI khi bấm nút, chặn nhấn liên tiếp. Đổi kỳ hủy yêu cầu cũ;
  phản hồi muộn không được gán vào kỳ mới. Lỗi AI chỉ nằm trong thẻ nhận xét, số liệu Room vẫn xem được.
- `ProgressInsight` gắn kỳ, mốc thời gian và fingerprint số liệu. Dữ liệu thay đổi thì nhận xét cũ
  có nhãn cần cập nhật; không tự gọi AI lại. Không hiển thị nhận xét của kỳ/mốc khác.
  Giữ **một nhận xét gần nhất** dưới dạng JSON trong SavedStateHandle để khôi phục màn hình/process
  khi Android còn trạng thái. Đây không phải cache bền vững trong Room: mở phiên app hoàn toàn mới
  có thể cần tạo lại nhận xét. Không có bảng insight/schema/version/dependency mới.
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
- Chỉ nạp khi **toàn bộ level_rewards trống**. Danh mục đang có, kể cả một phần hoặc do server tải,
  không bị ghi đè hay tự bổ sung. Không đổi UID, trạng thái, thời điểm hoặc row_version thưởng đã mở/nhận.
  Huy hiệu Chăm chỉ trong danh mục mới mô tả đúng điều kiện cấp 4; không quảng cáo điều kiện streak
  chưa được triển khai. Nội dung danh mục cũ được giữ nguyên.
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
  Chưa áp dụng avatar/theme; chưa đánh dấu hoàn tất toàn bộ F35. Không đổi schema/version/dependency.
- `RewardCatalogIntegrationTest` có 16 tình huống dùng Room in-memory với hồ sơ thường,
  không chạy fake seeder hay gọi Supabase: nạp lần đầu, không nạp trùng/ghi đè cấu hình,
  giữ thưởng đã nhận, khôi phục thưởng thiếu, profile/config/danh mục thay đổi,
  rollback khi catalog/Outbox lỗi, thao tác đồng thời, nhận trực tiếp, cộng XP,
  đổi tài khoản và lỗi hẹn backup. Chạy cùng test Room tại Mục 3.2.
- Khi triển khai GET /config ở giai đoạn server: cấu hình server thắng theo 06;
  cần chốt cách phân biệt chưa tải danh mục với danh mục rỗng có chủ đích trước khi nối đồng bộ.

### 3.13 Rà UI phần D theo prototype (giai đoạn 1)

- Home đối chiếu m-home: lời chào/tên hồ sơ và avatar chữ, thẻ XP teal với thanh Sun,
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
  Dùng palette sáng/tối sẵn có; không đổi style chung của A, dependency, schema hoặc phiên bản DB.
- Phạm vi 09 vẫn áp dụng: ẩn thông báo/xếp hạng/đồng bộ. Chưa có Dùng/Đang dùng avatar/theme;
  chưa có thống kê XP theo kỳ và so sánh với kỳ trước. Không chép số liệu hoặc huy hiệu mẫu của HTML vào Room.
  F31 giữ nhãn Thời gian làm lại bài, F35 chưa đánh dấu hoàn tất phần áp dụng.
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

Sáu huy hiệu có điều kiện và tiến độ từ Room, tự ghi nhận một lần cùng Outbox, không cộng XP.
MainViewModel theo dõi trong phiên Activity; màn phần thưởng gộp huy hiệu cũ và mới.
Không đổi schema/version/dependency. Điều kiện: [Part_D_Huy_Hieu_Thanh_Tich.md](../document/project_structure/Part_D_Huy_Hieu_Thanh_Tich.md).
Nhánh này nối tiếp feature/d-progress, đã ghép origin/main; chờ Lead review/merge các nhóm theo thứ tự.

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
| D | `xp_ledger` · `level_rewards` (danh mục mặc định Mục 3.12) · `user_level_rewards` | `GamificationDao` (+ khối D trong `ProfileDao`, `ConversationDao`, `GameDao`, `AttemptDao`) |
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
