# PHÂN CÔNG PHÁT TRIỂN APP ANDROID — GIAI ĐOẠN 1

> Theo kiến trúc ở `06_Cau_Truc_Android_MVVM.md`.
> Giai đoạn này app **chạy độc lập**: Supabase Auth + gọi AI trực tiếp + Room. **Server và đồng bộ làm sau.**

---

## 1. Bảng phân công

| Người | Phụ trách | Công việc | Xong khi |
|---|---|---|---|
| **A** | **Khung + nền tảng + tài khoản** | • Tạo project, Hilt, `nav_main.xml`, BottomNav 5 tab, theme, layout loading / empty / error<br>• `utils/`, `di/`, `AppDatabase` + SQLCipher, `IConfigRepository` (trả giá trị mặc định), `SyncScheduler`<br>• `auth/`: đăng ký, đăng nhập, quên mật khẩu, 2FA, đăng xuất<br>• `profile/`: thiết lập và sửa hồ sơ; `MainViewModel` chọn màn đầu<br>• `feedback/`: chức năng mẫu theo Mục 10 của `06` (ghi Room + `outbox`) để cả nhóm làm theo | Đăng ký → đăng nhập → chọn cấp học → vào Home; gửi phản hồi thì Room có dòng `feedback` + `outbox` |
| **B** | **AI + Hỏi đáp** | • `integration/ai/`: DeepSeek, OpenAI (qua Vilao), `AiGateway` (lỗi thì đổi nhà cung cấp), `AiPrompts`<br>• `IAiRepository`: chặn nội dung xấu, quota, ghi `ai_usage_logs`<br>• `chat/`: hỏi text / ảnh / PDF, câu trả lời từng bước, cải thiện câu trả lời, kiểm tra câu hỏi trùng<br>• `SyncWorker` bản tối thiểu: tự trả lời câu hỏi chờ khi có mạng lại | Hỏi text / ảnh có câu trả lời; vượt quota thì báo lỗi; mất mạng thì câu hỏi chờ và tự gửi khi có mạng |
| **C** | **Game + làm bài** | • `QuizGrader` + unit test<br>• `IGameRepository`: lưu game AI sinh, lượt làm, câu trả lời, nộp bài<br>• Tạo game STANDARD / EXAM và Practice từ hội thoại<br>• 4 màn: thư viện game, danh sách màn, làm bài (3 loại câu hỏi, đồng hồ EXAM), kết quả | Tạo game 3 màn; làm bài khi tắt mạng, đúng / sai hiện ngay, có điểm và XP |
| **D** | **XP + các màn tổng hợp** | • `IGamificationRepository.addXp()`, `LevelCalculator`, streak, mở và nhận reward<br>• `history/`: danh sách, tìm kiếm, lọc môn, bookmark, ôn tập (+2 XP)<br>• `progress/`: số liệu từ Room, biểu đồ, nhận xét AI<br>• `home/`: XP / level / streak, chủ đề nên ôn | Hỏi AI hoặc nộp bài xong thì XP, level tăng; lịch sử và tiến độ xem được khi tắt mạng |

**Lý do gom nhóm:**

- **A** — phần cả nhóm phụ thuộc, phải xong trước.
- **B** — Chat dùng AI nhiều nhất; một người làm thì chốt định dạng câu trả lời AI nhanh.
- **C** — game, lượt làm, chấm bài dùng chung 5 bảng và nối tiếp nhau trên màn hình.
- **D** — Home cần cả XP lẫn lịch sử; lịch sử và tiến độ chỉ **đọc** dữ liệu của B, C.

Mỗi người tự viết unit test cho UseCase của mình (dùng `Fake…Repository`, mẫu ở Mục 10 của `06`).

---

## 2. Ai giữ file nào

| Người | Bảng Room (Entity + Dao) | Repository | `usecase/` và `ui/` |
|---|---|---|---|
| A | `users`, `app_settings`, `outbox`, `feedback` | `IAuthRepository`, `IAccountRepository`, `IConfigRepository`, `IFeedbackRepository` | `auth/`, `profile/`, `feedback/` |
| B | `conversations`, `messages`, `conversation_summary`, `ai_usage_logs` | `IAiRepository`, `IChatRepository` | `chat/` |
| C | `games`, `quizzes`, `questions`, `quiz_attempts`, `quiz_answers` | `IGameRepository` | `game/` |
| D | `xp_ledger`, `level_rewards`, `user_level_rewards` | `IGamificationRepository`, `IHistoryRepository`, `IProgressRepository` | `gamification/` (Reward), `history/`, `progress/`, `home/` |

Cộng lại 16 bảng; bảng thứ 17 là `notifications`, làm cùng phần thông báo ở giai đoạn sau.

F31 của D lưu khoảng đọc lại trong file JSON riêng theo owner/ngày; không thêm bảng Room.
DB v8 xuất dữ liệu thử v6/v7 sang JSON rồi gỡ hai bảng riêng, giữ 17 bảng chung; v5 đi thẳng v8.
Chi tiết: [Part_D_Thoi_Gian_On_Tap_F31.md](Part_D_Thoi_Gian_On_Tap_F31.md).
Không bổ sung bảng/API server hay loại Outbox trong giai đoạn này.

F32 lưu cache nhận xét bằng JSON cục bộ theo owner/kỳ, đọc lại sau phiên app mới và offline.
Không thêm bảng Room hoặc bảng server; file được dọn cùng owner khi chuyển tài khoản.
Chi tiết: [Part_D_Nhan_Xet_AI_F32.md](Part_D_Nhan_Xet_AI_F32.md).

- D cần thêm câu truy vấn đọc ở `ConversationDao` (của B) và `AttemptDao` (của C): chỉ **thêm hàm**, không sửa hàm có sẵn.
- File dùng chung (`AppModule`, `RepositoryModule`, `AppDatabase`, `nav_main.xml`, `strings.xml`, `AppConstants`): mỗi người chỉ thêm dòng vào khối của mình.

---

## 3. Điểm giao giữa các người

| Ai cung cấp | Cái gì | Ai dùng |
|---|---|---|
| A | Khung chạy được (5 tab trống) + nền tảng | B, C, D |
| B | Interface `IAiRepository` (`generateQuestions`, `insight`) | C (sinh câu hỏi), D (nhận xét tiến độ) |
| D | Interface `IGamificationRepository` (`addXp`, `hasXpToday`) | B (+5 XP khi hỏi), C (XP khi nộp bài) |
| C | `CreatePracticeFromChatUseCase` | B (nút "Luyện tập thêm" + `PracticeSetupDialog` trong Chat) |

**Thứ tự làm:**

1. A đẩy khung và nền tảng lên trước.
2. B và D **chốt chữ ký 2 interface** ở trên (chưa cần code bên trong) — người khác dùng `Fake…Repository` trong lúc chờ.
3. Bốn người làm song song phần của mình.
4. Ghép: B gắn nút Practice, D gắn Home, cả nhóm chạy thử luồng Hỏi AI → Practice → XP tăng.

A xong sớm hơn thì nhận phần đồng bộ ở giai đoạn sau (A đang giữ `outbox`, `app_settings`).

---

## 4. Chưa có server: chạy được gì, thiếu gì

**Nguyên tắc:** code giai đoạn 1 **không có lệnh gọi nào** tới server (`/api/v1/*`). Kiểm tra: `data/remote/pull/`, `push/`, `status/` còn trống.

### 4.1 Cần chuẩn bị (dịch vụ ngoài, không phải server của nhóm)

| Dịch vụ | Dùng cho | Khai báo ở `local.properties` |
|---|---|---|
| Supabase (chỉ phần **Auth**: Email + TOTP) | Đăng ký, đăng nhập, quên mật khẩu, 2FA | `SUPABASE_URL`, `SUPABASE_ANON_KEY` |
| AI chuẩn OpenAI qua Vilao: DeepSeek (chính), ChatGPT (dự phòng) | Hỏi AI, sinh câu hỏi, nhận xét | `DEEPSEEK_KEY_MAIN`, `DEEPSEEK_KEY_CONTENT`, `OPENAI_API_KEY` (chỉ debug; bản release lấy `ai.*` từ `GET /config`) |

Chưa cần: database trên Supabase, Supabase Storage, Firebase.

### 4.2 Chỗ nào trong `06` có gọi server — giai đoạn 1 xử lý thế nào

| Trong `06` | Giai đoạn 1 | Ai |
|---|---|---|
| Đăng nhập xong `syncRepository.loadAfterLogin()` tải cấu hình + hồ sơ (`GET /config`, `GET /sync/pull?entity=profile`) | Tự tạo 1 dòng hồ sơ trong Room nếu chưa có: `user_uid` = id Supabase Auth của phiên (đúng giá trị thật, có server không phải đổi), email lấy từ phiên | A |
| Cấu hình lấy từ `GET /config` | `IConfigRepository` trả `AppConstants.Defaults`; prompt mặc định nằm trong `AiPrompts` | A, B |
| Khóa AI nằm trong cấu hình | Đọc từ `local.properties` ⇒ **chỉ bản debug gọi được AI** | B |
| Danh mục reward đi kèm `GET /config` | Nạp sẵn dữ liệu mẫu vào bảng `level_rewards` | D |
| `SyncWorker` backup / kiểm tra / tải về | Chỉ làm bước trả lời câu hỏi chờ, **không** gọi `ISyncRepository` | B |
| Repository ghi `outbox` rồi hẹn đồng bộ | Giữ nguyên. Dòng `outbox` đứng ở `PENDING` là đúng, chờ giai đoạn sau gửi đi | Cả nhóm |
| Upload tệp lên Supabase Storage | Bỏ qua; tệp nằm trong bộ nhớ app và gửi thẳng cho AI | B |
| Nhãn "trạng thái đồng bộ" (Home, danh sách màn, kết quả bài), kéo làm mới, "Đồng bộ ngay" | Ẩn | C, D |
| Chuông thông báo và bảng xếp hạng (màn Home) | Ẩn | D |
| Phản hồi (F59) | Chạy được: lưu vào Room + `outbox`. Admin chỉ nhận được khi có đồng bộ | A |
| Retrofit + 4 Api + `AuthInterceptor`, plugin `google-services` | **Chưa thêm** — thiếu `API_BASE_URL` và `google-services.json` thì lỗi build / lỗi khởi tạo | A |

### 4.3 Chưa có ở giai đoạn 1 (bắt buộc cần server)

| Tính năng | Cần gì ở server |
|---|---|
| Backup, khôi phục khi đổi máy, dùng nhiều máy (F46) | `POST /sync/push`, `GET /sync/pull`, Supabase Storage |
| Admin đổi quota / prompt / model, khóa tài khoản | `GET /config`, Web Admin |
| Phản hồi tới tay Admin, Admin trả lời (F59) | `POST /sync/push`, `GET /sync/pull?entity=feedback` |
| Bảng xếp hạng tuần (F37) | `GET /leaderboard` |
| Thông báo, nhắc ôn, tổng kết (F38–F41, F60) | `GET /sync/pull?entity=notification`, Hangfire, FCM |

### 4.4 Hạn chế cần biết

- **Dữ liệu chỉ nằm trên máy:** đăng xuất (app xóa Room), gỡ app hoặc đổi máy là mất hết ⇒ A thêm hộp xác nhận khi đăng xuất.
- **Chỉ chạy bản debug:** bản release không chứa khóa AI nên chưa hỏi được AI.
- Quota, mốc level, XP dùng giá trị mặc định trong code; muốn đổi phải sửa `AppConstants.Defaults`.
