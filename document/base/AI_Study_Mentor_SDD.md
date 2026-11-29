# TÀI LIỆU THIẾT KẾ PHẦN MỀM (SDD)

## AI Study Mentor — Mobile Application

|                   |                                                                                                                                                                                                       |
| ----------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Dự án**         | AI Study Mentor Mobile Application                                                                                                                                                                    |
| **Tổ chức**       | BrightPath Learning                                                                                                                                                                                   |
| **Unit**          | Unit 22: Application Development                                                                                                                                                                      |
| **Loại tài liệu** | Software Design Document (SDD)                                                                                                                                                                        |
| **Mục đích**      | Tài liệu thiết kế kỹ thuật phục vụ phát triển ứng dụng                                                                                                                                                |
| **Phiên bản**     | 0.8 (đang xây dựng — Phần 1: Mục 1–3 + 3.8 + 3.9; đồng bộ với bộ sơ đồ `ERD_UML/` — OD-08…OD-17; 13/11/2026: backend + Web Admin chuyển sang ASP.NET Core MVC, OD-16; gộp thành 1 project theo mẫu SIMS, OD-17) |
| **Ngôn ngữ**      | Tiếng Việt (thuật ngữ kỹ thuật giữ tiếng Anh)                                                                                                                                                         |
| **Sơ đồ**         | PlantUML                                                                                                                                                                                              |
| **Kiến trúc**     | Android Kotlin (XML) · MVVM + Repository · Room + WorkManager · ASP.NET Core .NET 10 (MVC + Web API · Service + Repository · EF Core · Hangfire) + AI Gateway · Supabase (PostgreSQL, Auth, Storage) · Gemini / OpenAI · Firebase Cloud Messaging |

> **Trạng thái tài liệu:** Đang soạn theo từng phần. Phần này gồm **Mục 1, 2, 3** (kèm **3.8 — Cơ chế Game, Luyện tập & XP**, chốt OD-04/OD-04b, và **3.9 — Tham số hệ thống**). Các mục 4–10 (Use Case, Class, Sequence/Activity, Data, UI, Admin, Traceability) sẽ bổ sung ở các bước sau.

---

## 1. Giới thiệu

### 1.1 Mục đích tài liệu

Tài liệu này mô tả thiết kế kỹ thuật của hệ thống **AI Study Mentor** để đội phát triển (junior) của BrightPath Learning có thể hiện thực hóa ứng dụng. Tài liệu chuyển các yêu cầu chức năng (Functional Specification) và yêu cầu của brief thành:

- Kiến trúc hệ thống và trách nhiệm từng thành phần.
- Mô hình use case, mô hình lớp (class), và các luồng xử lý động (sequence/activity).
- Mô hình dữ liệu và thiết kế giao diện ở mức điều hướng.
- Ma trận truy vết (traceability) từ chức năng → thành phần thiết kế.

Tài liệu được viết theo cách tiếp cận **OOAD** và dùng **UML (PlantUML)** để diễn họa.

### 1.2 Phạm vi

**Trong phạm vi thiết kế (In scope — MVP):** 9 nhóm chức năng người dùng (Student, F01–F47, cùng F59–F60 bổ sung) và 5 nhóm chức năng quản trị (Admin, ADM01–ADM05).

| #   | Nhóm chức năng Student | Mã chức năng | Nguồn  |
| --- | ---------------------- | ------------ | ------ |
| 1   | Account & Profile      | F01–F05, F59 | Nhóm 1 |
| 2   | AI Q&A                 | F06–F14      | Nhóm 2 |
| 3   | History & Library      | F15–F20      | Nhóm 3 |
| 4   | AI Practice            | F21–F27      | Nhóm 4 |
| 5   | Progress Tracking      | F28–F32      | Nhóm 5 |
| 6   | Gamification           | F33–F37      | Nhóm 6 |
| 7   | Notifications          | F38–F41, F60 | Nhóm 7 |
| 8   | Security               | F42–F45      | Nhóm 8 |
| 9   | Offline & Sync         | F46–F47      | Nhóm 9 |

| #   | Nhóm chức năng Admin               | Mã chức năng | Nguồn |
| --- | ---------------------------------- | ------------ | ----- |
| 1   | Dashboard                          | ADM01.01–05  | ADM01 |
| 2   | User Management                    | ADM02.01–05  | ADM02 |
| 3   | AI Usage Management                | ADM03.01–05  | ADM03 |
| 4   | Notification & Feedback Management | ADM04.01–11  | ADM04 |
| 5   | Reports & Analytics                | ADM05.01–05  | ADM05 |

**Ngoài phạm vi (Out of scope):**

- **Monetization (Nhóm 10, F48–F51):** premium plan, priority response, theme purchase, ad control — để dành cho giai đoạn tương lai.
- **AI Learning Path (Nhóm 11, F52–F58):** hoãn sang **cải tiến tương lai** để ưu tiên hoàn thiện MVP; không có bảng/sơ đồ cho nhóm này.
- Không có vai trò **Teacher/Lecturer** trong hệ thống; toàn bộ nội dung học thuật do AI sinh ra.

### 1.3 Đối tượng đọc

- Đội phát triển mobile và backend (người đọc chính).
- Người phụ trách kiểm thử (dùng để xây Test Plan).
- Giảng viên/đánh giá (đối chiếu với yêu cầu brief).

### 1.4 Định nghĩa và thuật ngữ

| Thuật ngữ                              | Ý nghĩa                                                                                                                                                                                                                                                                                                  |
| -------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Student**                            | Người dùng cuối của mobile app (THCS/THPT/Đại học).                                                                                                                                                                                                                                                      |
| **Admin**                              | Nhân sự BrightPath vận hành hệ thống qua web dashboard.                                                                                                                                                                                                                                                  |
| **AI Provider**                        | Dịch vụ AI bên ngoài: **Gemini** (chính), **OpenAI** (dự phòng). Phục vụ các tác vụ ghi ở `ai_usage_logs.feature`: hỏi đáp bài tập (`chat`), trích xuất nội dung ảnh/tệp (`image_extract`), giải thích thêm (`enhance`), sinh câu hỏi Game/Practice (`game`, `practice`), nhận định học tập (`insight`). |
| **AI Gateway / Orchestration Service** | Thành phần backend điều phối mọi lệnh gọi AI API: chuẩn hóa prompt, kiểm soát chi phí/quota, timeout, kiểm tra schema JSON, chuyển dự phòng Gemini → OpenAI, ghi `ai_usage_logs` và che giấu khóa API.                                                                                                   |
| **Kiểm tra câu hỏi trùng lặp**         | Chỉ câu hỏi **đầu tiên** của hội thoại mới được so với `conversation_summary` (luôn chứa **đề bài gốc**) của **chính user**; ảnh/tệp được AI trích xuất đề bài trước. Trùng ⇒ popup đề xuất mở lại hội thoại cũ hoặc tiếp tục hội thoại mới. Không có bảng cache AI.                                     |
| **Offline-first**                      | Ứng dụng hoạt động được khi mất mạng, đồng bộ lại khi có mạng.                                                                                                                                                                                                                                           |
| **Outbox**                             | Bảng chờ trong Room lưu bài làm offline, mỗi bản ghi có `request_id` (UUID) để server chặn trùng khi đồng bộ. Câu hỏi soạn khi offline cũng được lưu chờ trong Room (`messages.request_id`, `request_state='RECEIVED'`).                                                                                 |
| **XP**                                 | Experience Points — điểm kinh nghiệm trong gamification.                                                                                                                                                                                                                                                 |
| **MVVM**                               | Mẫu kiến trúc client: View (XML/Activity/Fragment) – ViewModel (UI state) – Model/Repository.                                                                                                                                                                                                            |
| **Retrofit**                           | Thư viện HTTP client trên Android để gọi REST API qua HTTPS.                                                                                                                                                                                                                                             |
| **ASP.NET Core MVC**                   | Framework web của Microsoft (.NET 10) theo mẫu Model – View (Razor) – Controller; dùng cho Web Admin. Cùng host chứa **Web API** (`[ApiController]`) phục vụ Android. |
| **Service Layer**                      | Tầng nghiệp vụ backend (`I<Domain>Service`): Controller chỉ nhận/trả HTTP, mọi luật nghiệp vụ nằm ở Service. |
| **Repository / Unit of Work**          | Mẫu truy cập dữ liệu: Repository đóng gói truy vấn từng bảng; Unit of Work gom nhiều thao tác vào một transaction (cộng XP + mở reward, `/sync`). |
| **EF Core**                            | Entity Framework Core — ORM của .NET, Code-First migration, kết nối PostgreSQL qua provider Npgsql. |
| **Hangfire**                           | Thư viện chạy tác vụ nền/định kỳ trong ASP.NET Core (F38–F41, gửi thông báo đã lên lịch), lưu job trong PostgreSQL. |
| **DI**                                 | Dependency Injection — ASP.NET Core tiêm Service/Repository qua interface vào Controller. |
| **FCM**                                | Firebase Cloud Messaging — kênh đẩy push notification tới thiết bị Android.                                                                                                                                                                                                                              |
| **OOAD**                               | Object-Oriented Analysis and Design.                                                                                                                                                                                                                                                                     |
| **NFR**                                | Non-Functional Requirement.                                                                                                                                                                                                                                                                              |

### 1.5 Tài liệu tham chiếu

1. Assignment Part 1 Brief — Unit 22: Application Development.
2. AI Study Mentor — Functional Specification (Pre-ASM1 Baseline), v1.0 (FG-01…FG-13, OD-01…OD-07).
3. AI Study Mentor — Function List (58 chức năng, 11 nhóm).
4. AI Study Mentor — Admin MVP Functions (ADM01…ADM05).

### 1.6 Quyết định thiết kế (đã chốt / còn mở)

Các điểm còn mở được viết trung lập trong thiết kế; sẽ cập nhật khi chốt:

| Mã                   | Nội dung chờ chốt                                                                                                                                                                                                                                                                                                          | Ảnh hưởng tới                                  |
| -------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------- |
| ~~OD-01~~            | **ĐÃ CHỐT** — MVP = nhóm 1–9 (F01–F47, bổ sung F59–F60 theo OD-13) + ADM01–ADM05; Monetization và Learning Path ngoài phạm vi (xem Mục 1.2)                                                                                                                                                                                | Thứ tự triển khai, không đổi kiến trúc         |
| ~~OD-03~~            | **ĐÃ CHỐT** — Technology stack & AI provider (xem Mục 1.7)                                                                                                                                                                                                                                                                 | Kiến trúc Mục 3 đã áp dụng stack cụ thể        |
| ~~OD-04~~            | **ĐÃ CHỐT** — Cơ chế Game, Luyện tập & nguồn phát sinh XP (xem Mục 3.8); mốc level, `xp_reward`, accuracy, review time, leaderboard chốt ở Mục 3.9                                                                                                                                                                         | Thiết kế Gamification/Progress (mục 5–6)       |
| ~~OD-04b~~           | **ĐÃ CHỐT** — XP **đa nguồn** theo Function List (F33): chat + luyện tập + hoàn thành game; **bỏ** quy định demo "chỉ Game mới có XP"                                                                                                                                                                                      | Thiết kế Gamification & Progress; ERD; test    |
| ~~OD-05~~            | **ĐÃ CHỐT** — Không cache câu trả lời AI; chỉ kiểm tra câu hỏi đầu của hội thoại mới với **đề bài gốc trong `conversation_summary`** của chính user (xem Mục 3.6). Hạn mức quota chốt ở Mục 3.9                                                                                                                            | AI Orchestration Service (mục 3.6)             |
| ~~OD-07~~            | **ĐÃ CHỐT** — Outbox (`request_id`) + WorkManager; server chỉ insert, chấm xác minh, chặn trùng theo `request_id`; không merge/ghi đè (xem Mục 3.5)                                                                                                                                                                           | Offline & Sync (mục 3.5, sơ đồ 08, 12)         |
| ~~OD-02~~, ~~OD-06~~ | **Không áp dụng** trong phiên bản SDD này (đã gộp hoặc hủy so với Functional Specification v1.0)                                                                                                                                                                                                                           | —                                              |
| ~~OD-08~~            | **ĐÃ CHỐT** — Bổ sung **3 cột** (không thêm bảng cho mục này): `conversations.subject varchar(50)` — môn học do AI nhận diện ở câu trả lời đầu (F08, F19, F20, F29, ADM05.02); `users.subjects jsonb` — môn quan tâm (F04); `feedback.admin_note text` — ghi chú xử lý phản hồi (ADM04.10)                                 | ERD (`01_erd`), class diagram, sơ đồ 04, 10    |
| ~~OD-09~~            | **ĐÃ CHỐT** — Thêm bảng cấu hình **`app_settings`** (`setting_key` PK, `setting_value` jsonb, `description`, `updated_by` FK users, `updated_at`) ⇒ tổng **16 bảng**. Lưu quota, model AI, mốc level, số câu tối đa, thời gian EXAM…; Admin xem và chỉnh trên Web Admin (ADM03.03, ADM03.05). Giá trị mặc định xem Mục 3.9 | AI Gateway (mục 3.6), Admin (ADM03), ERD       |
| ~~OD-10~~            | **ĐÃ CHỐT** — **Hỏi AI khi offline (F47):** câu hỏi mới soạn khi offline được lưu Room (`messages.request_id`, `request_state='RECEIVED'`); WorkManager gửi khi có mạng, server chặn trùng theo `UNIQUE(conversation_id, request_id)` rồi chạy luồng hỏi đáp bình thường. Không thêm cột/bảng                              | Offline & Sync (mục 3.5, sơ đồ 04, 08, 10, 12) |
| ~~OD-11~~            | **ĐÃ CHỐT** — **XP khi ôn tập (F33):** thêm `source_type='review'` (2 XP khi ôn hội thoại có câu trả lời đã bookmark, 1 lần/hội thoại/ngày) và `'retake'` (2 XP khi làm lại quiz, 1 lần/quiz/ngày). Không thêm cột/bảng                                                                                                    | Gamification (mục 3.8.4, sơ đồ 05, 06, 11)     |
| ~~OD-12~~            | **ĐÃ CHỐT** — **Thông báo Admin (ADM04.04):** chỉ có trạng thái `scheduled` (đã lên lịch) và `sent` (đã gửi), **không có bản nháp**; chỉ sửa/xóa được thông báo `scheduled`                                                                                                                                                | Notification (sơ đồ 07)                        |
| ~~OD-14~~            | **ĐÃ CHỐT** — **Chấm bài trên máy (local-first):** khi tạo Game/EXAM/Practice, server trả **trọn gói** `games` + `quizzes` + `questions` (kể cả `correct_answer`, `accepted_answers`, `explanation`) để app lưu Room (mã hóa SQLCipher). App **chấm trên máy** cho mọi lượt làm (online và offline), ghi bài làm vào Outbox với trạng thái `PENDING`; WorkManager gửi `POST /sync` khi có mạng ⇒ `SYNCING` ⇒ `SYNCED` (lỗi 400/403 ⇒ `FAILED`). Server **chấm xác minh** từ `questions.correct_answer` trước khi cộng XP/mở reward. Thay cho quy định cũ "`correct_answer` không gửi xuống app". Không thêm cột/bảng PostgreSQL | Offline & Sync (mục 3.3, 3.5, 3.7), sơ đồ 05, 08, 11, 12, ERD |
| ~~OD-15~~            | **ĐÃ CHỐT** — **Liên kết tài khoản với Supabase Auth:** bỏ cột `users.password_hash` (mật khẩu do Supabase Auth băm và lưu ở `auth.users`, áp dụng cho cả đăng ký thủ công email/mật khẩu và social login sau này). Giữ `users.user_id bigserial` làm PK cho mọi FK; thêm `users.auth_user_id uuid UNIQUE NOT NULL` → `auth.users(id)`. Trigger `AFTER INSERT` trên `auth.users` tự tạo dòng `public.users` (`email`, `role='student'`, `status='active'`). Backend lấy `sub` trong JWT ⇒ tra `auth_user_id` ⇒ `user_id`. Vẫn **16 bảng** | ERD, class diagram, API Layer (mục 3.2, 3.4, 3.7) |
| ~~OD-13~~            | **ĐÃ CHỐT** — Bổ sung **F59 Send feedback** (ghi bảng `feedback`) và **F60 Notification inbox** (đọc `notifications`, cập nhật `is_read`) vào MVP; đánh số tiếp để không đổi mã cũ. Không thêm cột/bảng                                                                                                                    | Use case, Function List                        |
| ~~OD-16~~            | **ĐÃ CHỐT** — **Đổi công nghệ Backend + Web Admin** từ Next.js sang **ASP.NET Core .NET 10**: Web API (`[ApiController]`, giữ nguyên contract `/api/v1/*` cho Android) + Web Admin **MVC (Razor, Bootstrap 5, Chart.js)** gọi Service trực tiếp (bỏ `/api/admin/*`); kiến trúc **Controller → Service → Repository (EF Core Code-First + Npgsql)**; tác vụ định kỳ bằng **Hangfire** (bỏ `/api/cron/*`). **Giữ** Supabase PostgreSQL/Auth/Storage, FCM, Gemini/OpenAI ⇒ ERD, OD-15 và app Android không đổi. Chi tiết: `project_structure/03_Ke_Hoach_Chuyen_Doi_ASPNET_MVC.md` | Mục 1.7, 2.1, 3.1, 3.2, 3.4, 3.7; sơ đồ 04, 07 |
| ~~OD-17~~            | **ĐÃ CHỐT** — **Tổ chức mã nguồn Backend + Web Admin thành 1 project ASP.NET Core MVC** (`AIStudyMentor`) theo mẫu SIMS: `Controllers/` (MVC Admin) · `Controllers/Api/V1/` (API Android) · `Models/` · `DTOs/` · `Interfaces/` · `Services/` · `Repositories/` · `Integrations/` · `Data/` (AppDbContext, Entities, Migrations) · `Views/Shared/Partials/`; giao diện Admin dùng **CoreUI** (Bootstrap 5). Phân tầng Controller → Service → Repository **giữ nguyên**, chỉ tách bằng thư mục/namespace thay cho 5 project. Không đổi CSDL, API contract, OD-15. Chi tiết: `project_structure/02_Backend_WebAdmin_ASPNET_Structure.md` Mục 3.1, 5 | Mục 3.4 (vị trí code) |

### 1.7 Technology stack (đã chốt — nguồn: tài liệu demo triển khai v2.0)

| Tầng                     | Công nghệ                                                                                  | Ghi chú                                                                                       |
| ------------------------ | ------------------------------------------------------------------------------------------ | --------------------------------------------------------------------------------------------- |
| **Client (mobile)**      | Android native, **Kotlin + XML** (Activity/Fragment)                                       | Android bắt buộc; iOS **ngoài phạm vi** bản build này.                                        |
| **Kiến trúc client**     | **MVVM + Repository**                                                                      | View → ViewModel → Repository → data source.                                                  |
| **Giao tiếp mạng**       | **Retrofit / HTTPS**, REST                                                                 | Không lưu secret AI trên client.                                                              |
| **Web Admin** | **ASP.NET Core MVC (.NET 10)** với Razor Views, CSS và JavaScript | Web Admin và Web API dùng chung tầng Service và Repository. Controller quản trị trả về HTML cho trình duyệt, còn API trả JSON cho Android. |
| **Backend**              | **ASP.NET Core .NET 10 Web API** (Controllers) + **Service Layer** + **Repository** + **AI Gateway** | Xác thực (JwtBearer/Cookie), phân quyền (Policy), quota, nghiệp vụ.                           |
| **Truy cập dữ liệu**     | **EF Core** Code-First + **Npgsql** (`EFCore.NamingConventions` snake_case) + Unit of Work | Migration bằng `dotnet ef`; transaction cho XP/reward và `/sync`.                             |
| **Tác vụ định kỳ**       | **Hangfire** (`Hangfire.PostgreSql`)                                                       | F38–F41, gửi thông báo Admin đã lên lịch; dashboard `/hangfire` chỉ cho Admin.               |
| **CSDL**                 | **PostgreSQL** trên **Supabase**                                                           | PK/FK/CHECK/UNIQUE, index, transaction, user-scoping.                                         |
| **AI**                   | **Gemini** (chính) / **OpenAI** (dự phòng) qua AI Gateway (model chốt tại ngày triển khai) | Chat Q&A, trích xuất ảnh/tệp, giải thích thêm, sinh câu hỏi Game/Practice, nhận định học tập. |
| **Push**                 | **Firebase Cloud Messaging (FCM)** HTTP v1                                                 | Token lưu ở `users.fcm_token`; payload không chứa dữ liệu nhạy cảm.                           |
| **File storage**         | **Supabase Storage**                                                                       | Ảnh/tệp hợp lệ, giới hạn **< 5 MiB**, kiểm MIME.                                              |
| **Lưu cục bộ (offline)** | **Room (SQLite)** + **WorkManager**                                                        | Cache dữ liệu, Outbox (`request_id`), đồng bộ khi có mạng.                                    |
| **Auth & mật khẩu**      | **Supabase Auth** (mật khẩu do Supabase băm, lưu ở `auth.users`), TLS                      | Không log mật khẩu/khóa API; `public.users` không có cột mật khẩu, liên kết qua `auth_user_id` (OD-15). |

> Phần so sánh và biện minh lựa chọn công nghệ (3+ phương án mỗi hạng mục) thuộc **tài liệu Technology Research (P3/M2)**. Các hạng mục kế hoạch dự án (Gantt 14 tuần, ngân sách, phân công) nằm ở tài liệu **Project Plan** riêng — không đưa vào SDD này.

---

## 2. Tổng quan thiết kế

### 2.1 Bối cảnh hệ thống (System Context)

AI Study Mentor gồm hai ứng dụng khách — **Mobile App (Student)** và **Web Admin Dashboard (BrightPath)** — dùng chung một **Backend** và **cơ sở dữ liệu trung tâm**, tích hợp với **AI Provider** bên ngoài và các dịch vụ hạ tầng (lưu trữ ảnh, push notification).

```plantuml
@startuml
left to right direction
skinparam actorStyle awesome

actor "Student" as student
actor "Admin\n(BrightPath)" as admin

rectangle "AI Study Mentor System" as sys {
  component "Mobile App\n(Android • Kotlin + XML • MVVM)" as mobile
  component "Web Admin Dashboard\n(ASP.NET Core MVC)" as web
  component "Backend\n(ASP.NET Core Web API + Services + Repository + AI Gateway)" as backend
  database "PostgreSQL\n(Supabase)" as db
}

cloud "AI Provider\n(Gemini chính / OpenAI dự phòng)" as ai
cloud "Supabase Storage\n(ảnh, tệp < 5 MiB)" as storage
cloud "Firebase Cloud Messaging\n(FCM)" as push

student --> mobile
admin --> web
mobile --> backend
web --> backend
backend --> db
backend --> ai
backend --> storage
backend --> push
mobile ..> push : nhận push
@enduml
```

### 2.2 Actors (tác nhân)

| Actor                | Loại              | Mô tả                                                                                                                                                                               |
| -------------------- | ----------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Student**          | Người dùng chính  | Đăng ký, hỏi AI, ôn luyện, theo dõi tiến độ, dùng offline.                                                                                                                          |
| **Admin**            | Người vận hành    | Giám sát hệ thống, quản lý user/AI usage, gửi thông báo, xử lý phản hồi, báo cáo.                                                                                                   |
| **AI System**        | Tác nhân hệ thống | Phân tích câu hỏi và sinh câu trả lời/nội dung (thông qua AI Provider).                                                                                                             |
| **System/Scheduler** | Tác nhân hệ thống | Tác vụ định kỳ phía backend (**Hangfire** recurring job): tự gửi thông báo hệ thống F38–F41 (`notifications.created_by_admin` = NULL), tổng hợp thống kê. Đồng bộ offline do WorkManager trên thiết bị khởi tạo. |

### 2.3 Ràng buộc thiết kế (Design Constraints)

| Mã  | Ràng buộc                                     | Hệ quả thiết kế                                                                                                          |
| --- | --------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------ |
| C1  | MVP trong 14 tuần                             | Kiến trúc module hóa, ưu tiên nhóm CORE trước.                                                                           |
| C2  | Ngân sách phát triển & AI hạn chế             | Kiểm tra câu hỏi trùng lặp (mở lại hội thoại cũ), quota + ngưỡng cảnh báo chi phí, trần N ≤ 20 câu, ghi `ai_usage_logs`. |
| C3  | Đội ngũ junior                                | Chọn kiến trúc phân tầng rõ ràng, tránh phức tạp quá mức.                                                                |
| C4  | Android bắt buộc; iOS ngoài phạm vi bản build | Phát triển Android native bằng Kotlin + XML; không làm iOS trong 14 tuần.                                                |
| C5  | Tuân thủ GDPR, COPPA (người dùng nhỏ tuổi)    | Mã hóa dữ liệu, kiểm soát dữ liệu cá nhân, không quảng cáo cho trẻ.                                                      |
| C6  | Hoạt động offline với dữ liệu đã lưu          | Room (cache + Outbox) + WorkManager trên client.                                                                         |

### 2.4 Giả định và phụ thuộc (Assumptions & Dependencies)

- Có AI Provider thương mại cung cấp API ổn định (phụ thuộc bên ngoài).
- Thiết bị Student có lưu trữ cục bộ đủ cho lịch sử và tài nguyên offline.
- Kết nối mạng không ổn định là tình huống bình thường, phải xử lý được.
- Chống gian lận khi làm bài (OD-14): app chấm trên máy để phản hồi ngay, bài làm lưu trong Outbox kèm `request_id`; khi đồng bộ, **server chấm xác minh** từ `questions.correct_answer` và chỉ cộng XP/mở reward theo **kết quả của server** (không tin điểm do app gửi). Bài làm offline **vẫn được XP (lượt đầu) và vẫn mở khóa reward theo cấp độ** — quyết định này thay cho quy định "không nhận phần thưởng vật phẩm" của Functional Spec FG-11.

### 2.5 Nguyên tắc thiết kế (Design Principles)

| Nguyên tắc                 | Diễn giải                                                                                                               |
| -------------------------- | ----------------------------------------------------------------------------------------------------------------------- |
| **Layered / tách tầng**    | Tách Presentation – Domain – Data để dễ bảo trì và kiểm thử.                                                            |
| **Offline-first**          | Client hoạt động với dữ liệu cục bộ; đồng bộ khi online.                                                                |
| **AI cost-aware**          | Mọi lệnh gọi AI đi qua AI Gateway (quota, fallback, ghi `ai_usage_logs`); câu hỏi trùng được gợi ý mở lại hội thoại cũ. |
| **Security by design**     | Xác thực tập trung, mã hóa dữ liệu nhạy cảm, kiểm soát truy cập theo role.                                              |
| **Single source of truth** | DB trung tâm là nguồn dữ liệu chính thức; client là bản sao đồng bộ.                                                    |
| **Separation of clients**  | Mobile (Student) và Web (Admin) tách biệt, dùng chung API với phân quyền.                                               |

---

## 3. Kiến trúc hệ thống

### 3.1 Sơ đồ kiến trúc tổng thể

```plantuml
@startuml
skinparam componentStyle rectangle

package "Client Layer" {
  [Mobile App\n(Student)] as MobileApp
  [Web Admin Dashboard] as AdminWeb
}

package "Backend" {
  [API & MVC Controllers\n(Auth, Routing, Filters)] as Gateway
  [Application Services\n(Account, QnA, History,\nGame & Practice, Progress,\nGamification, Notification)] as AppSvc
  [AI Orchestration Service\n(quota + fallback + usage log)] as AIOrch
  [Admin Service\n(user mgmt, usage, reports)] as AdminSvc
  [Sync Service\n(Outbox, request_id)] as SyncSvc
  [Notification Service] as NotiSvc
  [Scheduler — Hangfire\n(F38–F41)] as Sched
}

package "Data Layer (Supabase)" {
  database "PostgreSQL" as DB
  [Supabase Storage\n(ảnh, tệp)] as Obj
}

cloud "AI Provider\n(Gemini / OpenAI)" as AIprov
cloud "FCM" as Push

MobileApp --> Gateway
AdminWeb --> Gateway
Gateway --> AppSvc
Gateway --> AdminSvc
Gateway --> SyncSvc
AppSvc --> AIOrch
AppSvc --> DB
AppSvc --> Obj
AIOrch --> AIprov
AIOrch --> DB
AdminSvc --> DB
AdminSvc --> NotiSvc
SyncSvc --> DB
NotiSvc --> DB
NotiSvc --> Push
AppSvc --> NotiSvc
Sched --> NotiSvc
Push ..> MobileApp
@enduml
```

### 3.2 Mô tả các thành phần

| Thành phần                             | Trách nhiệm chính                                                                                                                                                                                                                                                                                                                                  | Chức năng liên quan   |
| -------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------- |
| **Mobile App (Student)**               | UI, nghiệp vụ phía client, cache Room, Outbox + WorkManager.                                                                                                                                                                                                                                                                                       | F01–F47, F59–F60      |
| **Web Admin Dashboard**                | Giao diện vận hành cho BrightPath — ASP.NET Core MVC (Razor), Controller gọi Admin Service trực tiếp.                                                                                                                                                                                                                                                                                                               | ADM01–ADM05           |
| **API Gateway / Auth**                 | Điểm vào duy nhất (ASP.NET Core Controllers; **JwtBearer** cho App, **Cookie** cho Admin, Authorization Policy); xác thực token **Supabase Auth** (`sub` ⇒ `users.auth_user_id` ⇒ `user_id`, OD-15), phân quyền theo role, định tuyến.                                                                                                                                                                                                                                                             | F02, F42–F44          |
| **Application Services**               | Nghiệp vụ Student: tài khoản, Q&A (kèm kiểm tra câu hỏi trùng lặp), lịch sử, Game & Practice, tiến độ, gamification, thông báo.                                                                                                                                                                                                                    | F01–F47, F59–F60      |
| **AI Gateway / Orchestration Service** | Cổng **duy nhất** gọi AI API; chuẩn hóa prompt theo education level/explanation style; kiểm soát quota/chi phí; timeout + kiểm tra schema JSON; chuyển dự phòng **Gemini → OpenAI**; ghi `ai_usage_logs` (feature, provider, status, error_message); che giấu khóa API. Tác vụ: `chat`, `image_extract`, `enhance`, `game`, `practice`, `insight`. | F06–F14, F21–F27, F32 |
| **Admin Service**                      | Thống kê, quản lý user, theo dõi AI usage/chi phí, báo cáo; đọc/ghi cấu hình `app_settings` (quota, model AI…).                                                                                                                                                                                                                                    | ADM01–ADM05           |
| **Sync Service**                       | Nhận **mọi** bài làm (online và offline, đã được app chấm trên máy) từ Outbox (`POST /sync`); chỉ insert `quiz_attempts`/`quiz_answers`; chấm xác minh; chặn trùng theo `request_id`; cộng XP lượt đầu và kiểm tra mở khóa reward. Nhận câu hỏi soạn khi offline (`messages.request_id`) và chuyển vào luồng hỏi đáp bình thường. Không merge/ghi đè dữ liệu khác.                                     | F46–F47               |
| **Notification Service**               | Ghi `notifications` (1 dòng / 1 người nhận) và gửi push qua FCM (nhắc ôn, cảnh báo lỗi lặp, động viên, tổng kết, thông báo Admin); token lỗi `UNREGISTERED` ⇒ xóa `users.fcm_token`.                                                                                                                                                               | F38–F41, ADM04        |
| **Scheduler**                          | Tác vụ định kỳ (**Hangfire**) tự tạo thông báo hệ thống F38–F41 (`created_by_admin` = NULL) và tổng hợp thống kê.                                                                                                                                                                                                                                                 | F38–F41, ADM01        |
| **PostgreSQL** (Supabase)              | Nguồn dữ liệu chính thức — **16 bảng** (user, hội thoại, game/quiz/câu hỏi/bài làm, XP, reward, notification, ai_usage_logs, feedback, app_settings); FCM token ở `users.fcm_token`.                                                                                                                                                               | tất cả                |
| **Supabase Storage**                   | Lưu ảnh/tệp upload (mã hóa, < 5 MiB).                                                                                                                                                                                                                                                                                                              | F07, F44              |
| **AI Provider (Gemini / OpenAI)**      | Sinh câu trả lời/nội dung AI (bên ngoài); Gemini là nhà cung cấp chính, OpenAI dự phòng.                                                                                                                                                                                                                                                           | F06–F14, F21–F27, F32 |
| **FCM**                                | Hạ tầng đẩy thông báo tới thiết bị Android.                                                                                                                                                                                                                                                                                                        | F38–F41               |

> Stack cụ thể của từng thành phần đã chốt ở **Mục 1.7**. Phần so sánh/biện minh công nghệ thuộc tài liệu Technology Research (P3/M2).

### 3.3 Kiến trúc Client (Mobile App) — MVVM + Repository, offline-first

```plantuml
@startuml
skinparam componentStyle rectangle

package "Mobile App (Android • Kotlin)" {
  package "View (XML)" {
    [Activity / Fragment]
    [XML Layout / Widgets]
  }
  package "ViewModel" {
    [ViewModel\n(UI state: LiveData/StateFlow)]
  }
  package "Model / Data" {
    [Repository]
    [Remote Data Source\n(Retrofit API client)]
    [Local Data Source\n(Room / SQLite)]
    [Outbox + WorkManager\n(request_id)]
    [Secure Storage\n(token, file mã hóa)]
  }
}

[Activity / Fragment] --> [XML Layout / Widgets]
[Activity / Fragment] --> [ViewModel\n(UI state: LiveData/StateFlow)]
[ViewModel\n(UI state: LiveData/StateFlow)] --> [Repository]
[Repository] --> [Remote Data Source\n(Retrofit API client)]
[Repository] --> [Local Data Source\n(Room / SQLite)]
[Repository] --> [Outbox + WorkManager\n(request_id)]
[Repository] --> [Secure Storage\n(token, file mã hóa)]
@enduml
```

**Vai trò các thành phần (MVVM):**

- **View (Activity/Fragment + XML):** hiển thị UI và nhận tương tác; quan sát state từ ViewModel; không chứa nghiệp vụ. Mỗi màn hình có trạng thái **loading/empty/error** (theo Definition of Done của nhóm).
- **ViewModel:** giữ UI state (LiveData/StateFlow), gọi Repository, xử lý logic trình bày; sống sót qua xoay màn hình; không tham chiếu trực tiếp View.
- **Repository:** nguồn sự thật cho ViewModel; quyết định lấy dữ liệu từ **Remote** (Retrofit) hay **Local** (Room/SQLite); ghi bài làm offline vào **Outbox**, lưu câu hỏi soạn khi offline (`request_state='RECEIVED'`) và dùng **secure storage**; thực thi offline-first.
- **Remote Data Source:** gọi REST API qua Retrofit/HTTPS; **không** chứa khóa AI (mọi lệnh AI đi qua backend).
- **Local Data Source (Room):** cache hội thoại và bài đã làm của chính user; lưu **trọn gói** Game/EXAM/Practice (`games`, `quizzes`, `questions` kèm `correct_answer`, `accepted_answers`, `explanation`) để làm và chấm bài ngay trên máy (OD-14).
- **Outbox + WorkManager:** Outbox là bảng Room lưu bài làm đã chấm trên máy, mỗi bản ghi có `request_id` (UUID) và trạng thái `PENDING` → `SYNCING` → `SYNCED` / `FAILED`; WorkManager gọi `POST /sync` khi có mạng (và gửi các câu hỏi đang chờ), lỗi mạng/5xx thì thử lại có backoff, lỗi 400/403 thì đánh dấu `FAILED`.
- **Secure Storage:** lưu token phiên và dữ liệu nhạy cảm ở dạng **mã hóa**.

### 3.4 Kiến trúc Backend — phân tầng

```drawio
<mxfile>
  <diagram id="T_nKzVwxt60fxs97xG6n" name="Page-1">
    <mxGraphModel dx="953" dy="2046" grid="1" gridSize="10" guides="1" tooltips="0" connect="1" arrows="1" fold="1" page="1" pageScale="1" pageWidth="850" pageHeight="1100" math="0" shadow="0">
      <root>
        <mxCell id="0" />
        <mxCell id="1" parent="0" />
        <UserObject label="" plantUmlData="{&#xa;  &quot;data&quot;: &quot;@startuml\nskinparam componentStyle rectangle\n\npackage \&quot;Backend\&quot; {\n  [API Layer\\n(MVC + API Controllers, filters,\\nauthN/authZ, quota)] as API\n  [Service Layer\\n(business logic)] as SVC\n  [AI Gateway\\n(quota + fallback + usage log)] as AIO\n  [Repository + Unit of Work\\n(EF Core)] as REPO\n  [Integration Layer\\n(Gemini/OpenAI, FCM, Supabase Storage)] as INT\n}\n\nAPI --&gt; SVC\nSVC --&gt; AIO\nSVC --&gt; REPO\nAIO --&gt; INT\nSVC --&gt; INT\nREPO --&gt; [PostgreSQL]\n@enduml&quot;,&#xa;  &quot;config&quot;: null&#xa;}" id="plantuml-1">
          <mxCell connectable="0" parent="1" style="group;transparentBounds=1;editIcon=1;lockedGroup=0;groupPadding=10 145 10 10;" vertex="1">
            <mxGeometry as="geometry" />
          </mxCell>
        </UserObject>
        <UserObject label="PostgreSQL" plantUmlId="n_0" plantUmlBaseStyle="rounded=1;absoluteArcSize=1;arcSize=6;fillColor=#F1F1F1;strokeColor=#181818;fontSize=14;whiteSpace=wrap;" plantUmlBaseValue="PostgreSQL" id="n_0">
          <mxCell parent="plantuml-1" style="rounded=1;absoluteArcSize=1;arcSize=6;fillColor=#F1F1F1;strokeColor=#181818;fontSize=14;whiteSpace=wrap;" vertex="1">
            <mxGeometry height="49" width="114" x="488.53" y="360" as="geometry" />
          </mxCell>
        </UserObject>
        <UserObject label="Backend" plantUmlId="c_1" plantUmlBaseStyle="shape=folder;tabWidth=67;tabHeight=23;tabPosition=left;html=1;whiteSpace=wrap;fillColor=none;strokeColor=#000000;strokeWidth=1.5;fontSize=14;fontStyle=1;fontColor=#000000;align=left;verticalAlign=top;spacingLeft=2;spacingTop=-4;" plantUmlBaseValue="Backend" id="c_1">
          <mxCell parent="plantuml-1" style="shape=folder;tabWidth=67;tabHeight=23;tabPosition=left;html=1;whiteSpace=wrap;fillColor=none;strokeColor=#000000;strokeWidth=1.5;fontSize=14;fontStyle=1;fontColor=#000000;align=left;verticalAlign=top;spacingLeft=2;spacingTop=-4;" vertex="1">
            <mxGeometry height="560" width="640" x="70" y="-60" as="geometry" />
          </mxCell>
        </UserObject>
        <UserObject label="" plantUmlId="e_8" plantUmlBaseStyle="strokeColor=#181818;fontColor=#000000;fontSize=13;html=1;endArrow=classicThin;endFill=1;curved=0;rounded=0;endSize=6;sourcePerimeterSpacing=0;targetPerimeterSpacing=0;" plantUmlBaseValue="" id="e_8">
          <mxCell edge="1" parent="plantuml-1" source="n_3" style="strokeColor=#181818;fontColor=#000000;fontSize=13;html=1;endArrow=classicThin;endFill=1;curved=0;rounded=0;endSize=6;sourcePerimeterSpacing=0;targetPerimeterSpacing=0;" target="n_4">
            <mxGeometry relative="1" as="geometry" />
          </mxCell>
        </UserObject>
        <UserObject label="" plantUmlId="e_9" plantUmlBaseStyle="strokeColor=#181818;fontColor=#000000;fontSize=13;html=1;endArrow=classicThin;endFill=1;curved=0;rounded=0;endSize=6;sourcePerimeterSpacing=0;targetPerimeterSpacing=0;" plantUmlBaseValue="" id="e_9">
          <mxCell edge="1" parent="plantuml-1" source="n_3" style="strokeColor=#181818;fontColor=#000000;fontSize=13;html=1;endArrow=classicThin;endFill=1;curved=0;rounded=0;endSize=6;sourcePerimeterSpacing=0;targetPerimeterSpacing=0;" target="n_5">
            <mxGeometry relative="1" as="geometry" />
          </mxCell>
        </UserObject>
        <UserObject label="" plantUmlId="e_10" plantUmlBaseStyle="strokeColor=#181818;fontColor=#000000;fontSize=13;html=1;endArrow=classicThin;endFill=1;curved=0;rounded=0;endSize=6;sourcePerimeterSpacing=0;targetPerimeterSpacing=0;" plantUmlBaseValue="" id="e_10">
          <mxCell edge="1" parent="plantuml-1" source="n_4" style="strokeColor=#181818;fontColor=#000000;fontSize=13;html=1;endArrow=classicThin;endFill=1;curved=0;rounded=0;endSize=6;sourcePerimeterSpacing=0;targetPerimeterSpacing=0;" target="n_6">
            <mxGeometry relative="1" as="geometry" />
          </mxCell>
        </UserObject>
        <UserObject label="" plantUmlId="e_12" plantUmlBaseStyle="strokeColor=#181818;fontColor=#000000;fontSize=13;html=1;endArrow=classicThin;endFill=1;curved=0;rounded=0;endSize=6;sourcePerimeterSpacing=0;targetPerimeterSpacing=0;" plantUmlBaseValue="" id="e_12">
          <mxCell edge="1" parent="plantuml-1" source="n_5" style="strokeColor=#181818;fontColor=#000000;fontSize=13;html=1;endArrow=classicThin;endFill=1;curved=0;rounded=0;endSize=6;sourcePerimeterSpacing=0;targetPerimeterSpacing=0;" target="n_0">
            <mxGeometry relative="1" as="geometry" />
          </mxCell>
        </UserObject>
        <UserObject label="Repository + Unit of Work&#xa;(EF Core)" plantUmlId="n_5" plantUmlBaseStyle="rounded=1;absoluteArcSize=1;arcSize=6;fillColor=#F1F1F1;strokeColor=#181818;fontSize=14;whiteSpace=wrap;" plantUmlBaseValue="Repository + Unit of Work&#xa;(EF Core)" id="n_5">
          <mxCell parent="plantuml-1" style="rounded=1;absoluteArcSize=1;arcSize=6;fillColor=#F1F1F1;strokeColor=#181818;fontSize=14;whiteSpace=wrap;" vertex="1">
            <mxGeometry height="49" width="206" x="442.53" y="235" as="geometry" />
          </mxCell>
        </UserObject>
        <UserObject label="Service Layer&#xa;(business logic)" plantUmlId="n_3" plantUmlBaseStyle="rounded=1;absoluteArcSize=1;arcSize=6;fillColor=#F1F1F1;strokeColor=#181818;fontSize=14;whiteSpace=wrap;" plantUmlBaseValue="Service Layer&#xa;(business logic)" id="n_3">
          <mxCell parent="plantuml-1" style="rounded=1;absoluteArcSize=1;arcSize=6;fillColor=#F1F1F1;strokeColor=#181818;fontSize=14;whiteSpace=wrap;" vertex="1">
            <mxGeometry height="49" width="122.53218059558122" x="320.0006026256805" y="120" as="geometry" />
          </mxCell>
        </UserObject>
        <UserObject label="" plantUmlId="e_11" plantUmlBaseStyle="strokeColor=#181818;fontColor=#000000;fontSize=13;html=1;endArrow=classicThin;endFill=1;curved=1;rounded=0;endSize=6;sourcePerimeterSpacing=0;targetPerimeterSpacing=0;" plantUmlBaseValue="" id="e_11">
          <mxCell edge="1" parent="plantuml-1" source="n_3" style="strokeColor=#181818;fontColor=#000000;fontSize=13;html=1;endArrow=classicThin;endFill=1;curved=1;rounded=0;endSize=6;sourcePerimeterSpacing=0;targetPerimeterSpacing=0;exitX=0.5;exitY=1;exitDx=0;exitDy=0;entryX=0.5;entryY=0;entryDx=0;entryDy=0;" target="n_6">
            <mxGeometry relative="1" x="-0.3143" y="23.95" as="geometry">
              <mxPoint x="67.15555555555557" y="225.00000000000023" as="sourcePoint" />
              <mxPoint x="90.63194050179231" y="394" as="targetPoint" />
            </mxGeometry>
          </mxCell>
        </UserObject>
        <UserObject label="AI Gateway&#xa;(quota + fallback + usage log)" plantUmlId="n_4" plantUmlBaseStyle="rounded=1;absoluteArcSize=1;arcSize=6;fillColor=#F1F1F1;strokeColor=#181818;fontSize=14;whiteSpace=wrap;" plantUmlBaseValue="AI Gateway&#xa;(quota + fallback + usage log)" id="n_4">
          <mxCell parent="plantuml-1" style="rounded=1;absoluteArcSize=1;arcSize=6;fillColor=#F1F1F1;strokeColor=#181818;fontSize=14;whiteSpace=wrap;" vertex="1">
            <mxGeometry height="49" width="197.93659942363112" x="120.00328688862999" y="235" as="geometry" />
          </mxCell>
        </UserObject>
        <UserObject label="Integration Layer&#xa;(Gemini/OpenAI, FCM, Supabase Storage)" plantUmlId="n_6" plantUmlBaseStyle="rounded=1;absoluteArcSize=1;arcSize=6;fillColor=#F1F1F1;strokeColor=#181818;fontSize=14;whiteSpace=wrap;" plantUmlBaseValue="Integration Layer&#xa;(Gemini/OpenAI, FCM, Supabase Storage)" id="n_6">
          <mxCell parent="plantuml-1" style="rounded=1;absoluteArcSize=1;arcSize=6;fillColor=#F1F1F1;strokeColor=#181818;fontSize=14;whiteSpace=wrap;" vertex="1">
            <mxGeometry height="49" width="261.344860710855" x="190.0027202049312" y="360" as="geometry" />
          </mxCell>
        </UserObject>
        <UserObject label="API Layer&#xa;(MVC + API Controllers, filters,&#xa;authN/authZ, quota)" plantUmlId="n_2" plantUmlBaseStyle="rounded=1;absoluteArcSize=1;arcSize=6;fillColor=#F1F1F1;strokeColor=#181818;fontSize=14;whiteSpace=wrap;" plantUmlBaseValue="API Layer&#xa;(MVC + API Controllers, filters,&#xa;authN/authZ, quota)" id="n_2">
          <mxCell parent="1" style="rounded=1;absoluteArcSize=1;arcSize=6;fillColor=#F1F1F1;strokeColor=#181818;fontSize=14;whiteSpace=wrap;" vertex="1">
            <mxGeometry height="62" width="167.08933717579254" x="300.0020243355748" y="18" as="geometry" />
          </mxCell>
        </UserObject>
        <UserObject label="" plantUmlId="e_7" plantUmlBaseStyle="strokeColor=#181818;fontColor=#000000;fontSize=13;html=1;endArrow=classicThin;endFill=1;curved=0;rounded=0;endSize=6;sourcePerimeterSpacing=0;targetPerimeterSpacing=0;" plantUmlBaseValue="" id="e_7">
          <mxCell edge="1" parent="1" source="n_2" style="strokeColor=#181818;fontColor=#000000;fontSize=13;html=1;endArrow=classicThin;endFill=1;curved=0;rounded=0;endSize=6;sourcePerimeterSpacing=0;targetPerimeterSpacing=0;" target="n_3">
            <mxGeometry relative="1" as="geometry" />
          </mxCell>
        </UserObject>
      </root>
    </mxGraphModel>
  </diagram>
</mxfile>

```

**Vai trò các tầng:**

- **API Layer (ASP.NET Core Controllers — `[ApiController]` cho Android, MVC Area `Admin` cho Web Admin):** nhận request, kiểm tra đầu vào, xác thực token Supabase Auth & phân quyền theo role (Student/Admin), áp quota.
- **Service Layer:** nghiệp vụ theo từng domain (kể cả kiểm tra câu hỏi trùng lặp trong lịch sử của user).
- **AI Gateway:** cổng duy nhất tới AI API (quota/chi phí, timeout, schema validation, fallback Gemini → OpenAI, ghi `ai_usage_logs`).
- **Repository (EF Core + Npgsql):** truy cập PostgreSQL qua `AppDbContext`, tách business khỏi chi tiết lưu trữ; **Unit of Work** gom transaction (cộng XP + mở reward, `/sync`).
- **Integration:** gọi dịch vụ ngoài (Gemini/OpenAI, FCM HTTP v1, Supabase Storage).

### 3.5 Luồng Offline-first & đồng bộ (tổng quan)

Chi tiết ở sơ đồ `08_seq_offline_sync` và `12_act_offline_sync`; ở đây mô tả nguyên tắc (chốt OD-07):

1. **Khi online:** Repository lưu hội thoại và bài đã làm **của chính user** vào Room. Khi tạo Game/EXAM/Practice, server trả **trọn gói** game + các màn + toàn bộ câu hỏi (kèm `correct_answer`, `accepted_answers`, `explanation`) và app lưu hết vào Room (OD-14).
2. **Làm bài (online và offline — cùng một luồng):** app **chấm trên máy** từng câu từ dữ liệu Room (phản hồi tức thời F27), nộp bài thì tính điểm và ghi bài làm + **Outbox** kèm `request_id` (UUID), trạng thái `PENDING` ("Chờ đồng bộ"). **Khi offline:** Student xem lại được hội thoại/Game/bài đã làm và **làm được mọi màn đã tải về**. Student **vẫn soạn được câu hỏi mới** (F47): câu hỏi lưu Room với `messages.request_id` (UUID) và `request_state='RECEIVED'`, hiển thị "Sẽ gửi khi có mạng". **Không** gọi AI và **không** tạo Game/Practice mới khi offline.
3. **Khi có mạng lại:** WorkManager gửi các **câu hỏi đang chờ** qua `POST /conversations/{id}/messages` (kèm `request_id`; server chặn trùng theo `UNIQUE(conversation_id, request_id)`, rồi chạy luồng kiểm tra trùng → AI trả lời → +5 XP như online; nếu là câu hỏi trùng thì popup mở hội thoại cũ / tiếp tục hội thoại mới hiện khi người dùng mở hội thoại đó). Với bài làm, WorkManager chuyển bản ghi sang `SYNCING` và gửi `POST /sync`. Server **chỉ insert** `quiz_attempts`/`quiz_answers` (không sửa dữ liệu khác, theo Functional Spec FG-11), **chấm xác minh** từ `questions.correct_answer` và **chặn trùng theo `request_id`** (bản ghi đã xử lý ⇒ trả kết quả cũ). Nhận 2xx ⇒ app chuyển bản ghi sang `SYNCED` ("Đã đồng bộ") và cập nhật điểm/XP/reward theo kết quả server. Không dùng server-wins/merge.
4. **XP & phần thưởng:** bài làm offline **vẫn cộng XP ở lượt làm đầu** (`is_xp_rewarded`) và **vẫn mở khóa reward theo cấp độ** như bài làm online (thay cho quy định "không nhận phần thưởng vật phẩm" của FG-11).
5. **Xử lý lỗi:** 400/403 ⇒ Outbox đánh dấu `FAILED`, không tự gửi lại; lỗi mạng/5xx ⇒ trả về `PENDING`, WorkManager thử lại có backoff.

### 3.6 Chiến lược quản lý chi phí AI (tổng quan)

Mọi tác vụ AI (`chat`, `image_extract`, `enhance`, `game`, `practice`, `insight`) đều đi qua **AI Gateway**. Hệ thống **không có bảng cache câu trả lời AI**; việc tiết kiệm chi phí dựa vào kiểm tra câu hỏi trùng lặp ở câu hỏi đầu của hội thoại mới, so với **đề bài gốc lưu trong `conversation_summary`** (chốt OD-05). Lịch sử chat (`messages` + `conversation_summary`) luôn được đồng bộ giữa Room (cache cục bộ) và PostgreSQL để người dùng xem lại bất cứ lúc nào. Chi tiết ở sơ đồ `04_seq_ask_question` và `10_act_ask_question`.

```plantuml
@startuml
start
:Nhận yêu cầu cần AI\n(câu hỏi / ảnh-tệp / sinh câu hỏi);
if (Ảnh / tệp?) then (có)
  :AI trích xuất nội dung thành text\n(ghi ai_usage_logs feature='image_extract');
endif
if (Câu hỏi ĐẦU của hội thoại mới?) then (có)
  :So với đề bài gốc trong conversation_summary\ncủa CHÍNH user;
  if (Trùng?) then (có)
    :Popup: mở lại hội thoại cũ\nhay tiếp tục hội thoại mới?;
    if (Người dùng chọn mở hội thoại cũ?) then (có)
      :Mở hội thoại cũ\n(không gọi AI);
      stop
    endif
  endif
endif
:Chuẩn hóa prompt\n(theo education level + explanation style);
:Kiểm tra quota;
:Gọi Gemini (chính);
if (Timeout / lỗi / sai schema?) then (có)
  :Gọi OpenAI (dự phòng);
endif
:Ghi ai_usage_logs\n(feature, provider, model, tokens, cost_usd, status, error_message);
:Trả kết quả cho Service Layer;
stop
@enduml
```

- **Kiểm tra câu hỏi trùng lặp:** chỉ áp dụng cho câu hỏi **đầu tiên** của hội thoại mới, so với **đề bài gốc** trong `conversation_summary` của **chính user** (bản tóm tắt luôn ghi đề bài ban đầu, cập nhật sau mỗi câu trả lời):
  - **Câu hỏi dạng text** ⇒ tìm trực tiếp trong `conversation_summary`.
  - **Ảnh / tệp** ⇒ AI trích xuất đề bài thành text (`image_extract`) rồi mới tìm.
  - **Đã có** ⇒ popup đề xuất **mở lại hội thoại cũ** để xem lại, hoặc **tiếp tục hội thoại mới** nếu người dùng muốn.
  - **Chưa có** (hoặc người dùng chọn tiếp tục) ⇒ tiếp tục hội thoại mới, gửi lên AI và nhận câu trả lời.
- **Môn học của hội thoại:** ở câu trả lời đầu tiên, AI trả kèm môn học ⇒ lưu `conversations.subject` (không phát sinh lệnh gọi AI riêng).
- **Cost/quality balance:** giới hạn quota theo user/tháng/chức năng; ngưỡng cảnh báo 70/90/100% quỹ; trần N ≤ 20 câu cho EXAM/Practice. Giá trị cụ thể lưu ở `app_settings` (xem Mục 3.9).
- **Giám sát:** `ai_usage_logs` là nguồn số liệu cho ADM03 (lượt gọi, token, chi phí, lỗi theo provider/feature).
- **An toàn AI:** prompt hạn chế PII, timeout, schema validation, fallback Gemini → OpenAI; vẫn lỗi ⇒ trả 503 và không lưu dữ liệu dở dang.

### 3.7 Vấn đề xuyên suốt (Cross-cutting Concerns)

| Khía cạnh              | Hướng thiết kế                                                                                                                                                                                                                                              |
| ---------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Bảo mật**            | Xác thực bằng **Supabase Auth** (mật khẩu do Supabase băm, lưu ở `auth.users`); API Layer xác minh JWT, đổi `sub` (= `users.auth_user_id`) sang `user_id`, chặn tài khoản `status='locked'`; phân quyền theo chủ sở hữu `user_id`; TLS; mã hóa dữ liệu nhạy cảm (user data, lịch sử, ảnh); dữ liệu quiz (kể cả `questions.correct_answer`) chỉ trả cho chủ sở hữu, lưu trong Room mã hóa SQLCipher, đáp án chỉ hiển thị sau khi người dùng trả lời; server chấm xác minh trước khi cộng XP (OD-14); 2FA tùy chọn (F42–F44); Web Admin chống CSRF bằng Anti-forgery token của ASP.NET Core. |
| **Phân quyền**         | Student chỉ truy cập dữ liệu của mình; Admin truy cập theo chức năng quản trị.                                                                                                                                                                              |
| **Ghi log & giám sát** | `ai_usage_logs` ghi lỗi AI, số lượt gọi, token, chi phí theo feature/provider (phục vụ ADM03); log ứng dụng bằng **Serilog**; theo dõi job định kỳ trên **Hangfire Dashboard** (chỉ Admin).                                                                                                                                                              |
| **Xử lý lỗi**          | Lỗi đầu vào, lỗi upload, lỗi AI đều có thông báo rõ ràng; lỗi AI được giám sát (ADM03.04).                                                                                                                                                                  |
| **Chống lạm dụng**     | Abuse detection với câu hỏi/nội dung không phù hợp (F45).                                                                                                                                                                                                   |

---

### 3.8 Cơ chế Game, Luyện tập & XP (chốt OD-04/OD-04b)

Mục này đặc tả luật nghiệp vụ cho **Gamification (F33–F36)** và **AI Practice (F21–F27)**, làm cơ sở cho ERD (`games`, `quizzes`, `questions`, `quiz_attempts`, `quiz_answers`, `xp_ledger`) và các sequence/activity (sơ đồ `05`, `06`, `11`).

#### 3.8.1 Game — người dùng tự tạo trò chơi theo chủ đề

Game là **chức năng chính** của luyện tập. Người dùng chủ động tạo game, không phụ thuộc lịch sử.

1. Tại **màn hình chính**, chọn **Game** → **"Tạo trò chơi mới"** → hiện **popup** nhập thông tin tạo game.
2. Người dùng chọn **kiểu game** (`games.game_mode`): **STANDARD** (mặc định, 3 màn luyện tập) hoặc **EXAM** (1 màn kiểm tra có giờ, xem 3.8.2).
3. Thông tin nhập chung:
   - **Chủ đề mong muốn** (topic) — bắt buộc.
   - **Loại câu hỏi**: `MULTIPLE_CHOICE` (quiz) · `FILL_BLANK` (điền chỗ trống) · `SHORT_ANSWER` (trả lời ngắn).
4. Với **STANDARD**, mỗi chủ đề tạo ra **mặc định 3 màn chơi** theo độ khó, **mỗi màn 10 câu**:

| Màn (stage) | difficulty | Số câu | Điểm/câu | Tổng điểm màn (`total_points`) |
| ----------- | ---------- | ------ | -------- | ------------------------------ |
| Dễ          | `EASY`     | 10     | **10**   | 100                            |
| Trung bình  | `MEDIUM`   | 10     | **20**   | 200                            |
| Khó         | `HARD`     | 10     | **30**   | 300                            |

> Mặc định nền là **10 điểm/câu**; MEDIUM và HARD nhân theo độ khó (20, 30). Giá trị này lưu ở `questions.points`, tổng ở `quizzes.total_points`.

**Ánh xạ dữ liệu:** 1 bản ghi `games` (`game_mode='STANDARD'`, `topic`) → sinh **3** bản ghi `quizzes` (`game_id` trỏ về games, `title` = chủ đề + "Màn 1/2/3", `difficulty_quizzes` = EASY/MEDIUM/HARD, `total_points` = 100/200/300, `time_limit_minutes` = NULL). AI sinh 10 câu cho từng màn, lưu vào `questions` (`question_type` do người dùng chọn, `points` theo độ khó). _(Loại câu hỏi chỉ lưu ở `questions`; nguồn, chế độ và số câu của màn là giá trị suy diễn — xem 3.8.6.)_

#### 3.8.2 Game — chế độ EXAM (1 màn kiểm tra, số câu tùy chỉnh)

EXAM là **kiểu game thứ hai**, chọn ngay trong popup "Tạo trò chơi mới". Đây là **bài kiểm tra có tính giờ** (chế độ TEST, nhận biết qua `quizzes.time_limit_minutes` có giá trị): người dùng chọn được **toàn bộ thông tin** và chỉ có **một màn duy nhất**.

| Thông tin         | STANDARD                                           | EXAM                                                                     |
| ----------------- | -------------------------------------------------- | ------------------------------------------------------------------------ |
| Chủ đề            | Người dùng nhập                                    | Người dùng nhập                                                          |
| Loại câu hỏi      | MULTIPLE_CHOICE / FILL_BLANK / SHORT_ANSWER        | MULTIPLE_CHOICE / FILL_BLANK / SHORT_ANSWER, **mặc định `MIXED`** (trộn) |
| Số câu            | Cố định 10 câu/màn                                 | **Người dùng chọn** (N, tối đa **20**)                                   |
| Độ khó            | EASY / MEDIUM / HARD theo màn                      | **Tự động `MIXED`** — AI trộn câu dễ, trung bình, khó                    |
| Số màn            | 3                                                  | **1**                                                                    |
| Chế độ (suy diễn) | PRACTICE — `time_limit_minutes` = NULL (không giờ) | **TEST** — `time_limit_minutes` có giá trị (có giờ)                      |
| Điểm/câu          | 10 / 20 / 30 theo màn                              | 10 / 20 / 30 theo **độ khó từng câu** (`questions.difficulty_questions`) |
| Tổng điểm màn     | 100 / 200 / 300                                    | `SUM(questions.points)` — **cộng theo độ khó từng câu**                  |

**Ánh xạ dữ liệu:** 1 bản ghi `games` (`game_mode='EXAM'`, `topic`) → sinh **1** bản ghi `quizzes` (`game_id`, `title` = chủ đề + "Exam", `difficulty_quizzes='MIXED'`, `total_points` = tổng điểm các câu theo độ khó, `time_limit_minutes`) + **N** bản ghi `questions`. Hoàn thành màn EXAM cộng XP như một màn game (`source_type='quiz'`).

#### 3.8.3 Luyện tập (Practice) — nút trong hội thoại hỏi bài

1. Tại màn hình **cuộc hội thoại hỏi bài tập**, có nút **"Luyện tập thêm về dạng bài này"**.
2. Bấm nút → hiện **popup giống popup Game**, nhưng **`title` được hệ thống điền sẵn** = dạng bài tập trong cuộc hội thoại hiện tại (để lấy các bài tương tự).
3. Người dùng **chọn độ khó, loại câu hỏi và số câu** (N, tối đa **20**) cho bộ luyện tập này.
4. Ấn **Tạo** → hệ thống sinh đúng **N câu** tương ứng (không giờ). Chỉ tạo được khi online.

**Ánh xạ dữ liệu:** 1 bản ghi `games` (`game_mode='PRACTICE'`, `conversation_id` trỏ về đoạn chat, `topic` lấy từ bối cảnh hội thoại — coi như một game để người dùng xem và chơi lại) + 1 bản ghi `quizzes` (`game_id` trỏ về games, `title`, `difficulty_quizzes` do người dùng chọn, `total_points` = SUM(points), `time_limit_minutes` = NULL) + **N** bản ghi `questions` (`question_type` do người dùng chọn).

> **Giới hạn số câu (EXAM & Practice):** backend kiểm tra **N ≤ 20** (đã chốt; lưu ở `app_settings.game.max_questions`) để kiểm soát thời gian sinh và chi phí AI (NFR hiệu năng/chi phí).

#### 3.8.4 Cơ chế điểm kinh nghiệm (XP)

XP **đa nguồn**, ghi vào `xp_ledger.source_type`, cộng dồn vào `users.total_xp`/`level`:

| Nguồn (`source_type`) | Hành động                                      | XP nhận được                  | Ghi chú                                                               |
| --------------------- | ---------------------------------------------- | ----------------------------- | --------------------------------------------------------------------- |
| `chat`                | Hỏi bài với AI                                 | **5 XP / 1 đoạn chat**        | Mỗi lượt hỏi–đáp với AI.                                              |
| `practice`            | Luyện tập với AI                               | **5 XP / 1 câu trả lời ĐÚNG** | Tính theo số câu đúng trong bộ N câu.                                 |
| `quiz`                | Hoàn thành 1 màn game (STANDARD/EXAM)          | `quizzes.xp_reward` của màn   | Lần làm đầu. EASY **20** · MEDIUM **40** · HARD **60** · EXAM **50**. |
| `review`              | Ôn lại hội thoại có câu trả lời AI đã bookmark | **2 XP**                      | `source_ref_id` = conversation_id; tối đa **1 lần/hội thoại/ngày**.   |
| `retake`              | Làm lại quiz đã hoàn thành                     | **2 XP**                      | `source_ref_id` = quiz_id; tối đa **1 lần/quiz/ngày**.                |

**XP ôn tập (chốt OD-11):** đáp ứng yêu cầu brief "XP for reviewing AI answers". Backend chỉ cộng khi trong `xp_ledger` **chưa có** dòng cùng `source_type` + `source_ref_id` trong ngày hôm nay ⇒ vẫn chống cày XP.

**Chống cộng trùng:** XP `practice`/`quiz` chỉ cộng **lần làm đầu** của mỗi lượt (`quiz_attempts.is_xp_rewarded`); các lần làm lại chỉ nhận XP `retake` theo giới hạn trên. Điều này giải quyết mâu thuẫn **OD-04b** — xác nhận XP đa nguồn theo Function List (F33), **bãi bỏ** quy định của bản demo rằng chỉ Game mới phát sinh XP.

**Mở khóa phần thưởng:** sau **mọi** lần cộng XP (kể cả XP từ bài làm offline khi đồng bộ), hệ thống cập nhật `users.total_xp`/`level` rồi kiểm tra `level_rewards.level_required <= users.level` ⇒ thêm `user_level_rewards` (`status='unclaimed'`) để người dùng nhận (claim). Mốc XP → level lấy từ `app_settings.xp.level_thresholds` (xem Mục 3.9).

**Phân biệt điểm (points) và XP:** _points_ (10/20/30 theo độ khó) là **điểm số làm bài trong màn game**; _XP_ là **điểm kinh nghiệm gamification** để lên cấp và mở khóa `level_rewards`. Hai đại lượng độc lập.

#### 3.8.5 Bảng tổng hợp chức năng ↔ thiết kế

| Yêu cầu (brief/Function List)                      | Hiện thực thiết kế                                                                                      |
| -------------------------------------------------- | ------------------------------------------------------------------------------------------------------- |
| F21–F23 tạo bài tập/quiz/ôn tập                    | `games(game_mode, conversation_id)` + `quizzes` + `questions`; ôn tập dùng `quiz_answers.need_remember` |
| F24–F26 MULTIPLE_CHOICE / short / fill-in-blank    | `questions.question_type` + `option_a..d` / `correct_answer` / `accepted_answers`                       |
| F27 phản hồi tức thời                              | `quiz_answers(is_correct, points_earned)` + `questions.explanation`                                     |
| F33 XP (hỏi / ôn tập / luyện tập / hoàn thành màn) | `xp_ledger(source_type ∈ {chat, practice, quiz, review, retake})`                                       |
| F34 Levels                                         | `users.level` (quy đổi từ `total_xp` theo `app_settings.xp.level_thresholds`)                           |
| F35–F36 avatar/theme/badge                         | `level_rewards` + `user_level_rewards` (mở khóa theo cấp độ)                                            |
| F37 Leaderboard                                    | Toàn cầu theo XP tuần: `SUM(xp_ledger.xp_amount)` theo user (D12)                                       |

#### 3.8.6 Tối ưu cấu trúc CSDL (bỏ trường dư thừa)

Rà soát lại lược đồ, bỏ các trường **suy diễn được** hoặc **trùng lặp** để chuẩn hóa, vẫn giữ đủ chức năng:

| Bảng.trường (đã bỏ)        | Lý do bỏ                                                                                                           | Lấy lại khi cần                |
| -------------------------- | ------------------------------------------------------------------------------------------------------------------ | ------------------------------ |
| `games.question_type`      | Trùng — loại câu hỏi đã lưu ở `questions.question_type`. `games` chỉ giữ nhóm (mode + topic + liên kết hội thoại). | Đọc từ `questions` của game.   |
| `quizzes.topic`            | Trùng với `quizzes.title`; chủ đề lấy từ `games.topic`.                                                            | Dùng `title` / `games.topic`.  |
| `quizzes.source`           | Suy ra từ `games.game_mode`: PRACTICE ⇒ chat; STANDARD/EXAM ⇒ game.                                                | Join `games`.                  |
| `quizzes.mode`             | Suy ra từ `time_limit_minutes`: NULL ⇒ PRACTICE; có giá trị ⇒ TEST (EXAM).                                         | Kiểm tra `time_limit_minutes`. |
| `quizzes.question_type`    | Trùng — mỗi câu đã có `questions.question_type`.                                                                   | Đọc từ `questions`.            |
| `quizzes.total_questions`  | Suy ra được: `COUNT(questions)` theo `quiz_id` (trần 20 ở EXAM/Practice).                                          | Đếm khi đọc/hiển thị.          |
| `quizzes.conversation_id`  | Liên kết hội thoại chuyển sang `games.conversation_id` (chỉ PRACTICE).                                             | Join `games`.                  |
| `quiz_attempts.score_pct`  | Suy ra được: `score / quizzes.total_points × 100`.                                                                 | Tính khi đọc/hiển thị.         |
| `quiz_attempts.exp_earned` | `xp_ledger` là nguồn sự thật của XP (source_ref_id = attempt); cờ `is_xp_rewarded` đã chống cộng trùng.            | SUM `xp_ledger` theo attempt.  |

> **Giữ lại có chủ đích (denormalization hợp lý):** `quizzes.user_id` (anchor sở hữu — phân quyền/liệt kê "thư viện của tôi" không cần join `games`); `quizzes.total_points` (tổng điểm màn, dùng để hiển thị và tính tỷ lệ); `users.total_xp`/`level`/`streak` (cache gamification đọc liên tục). `quizzes` còn **8 cột dữ liệu**; tổng **16 bảng** (15 bảng nghiệp vụ + `app_settings`, OD-09).

---

### 3.9 Tham số hệ thống (chốt — lưu ở `app_settings`)

Các giá trị dưới đây là **mặc định ban đầu**. Tham số vận hành được lưu trong bảng `app_settings` (key – value jsonb) để Admin chỉnh trên Web Admin (ADM03.03, ADM03.05) mà không cần triển khai lại; các lựa chọn kỹ thuật (D7–D10) là quyết định thiết kế, không lưu trong bảng.

| Mã  | Tham số                         | Giá trị chốt                                                                                                                                                                           | Nơi lưu / áp dụng                                                 |
| --- | ------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------- |
| D1  | Mốc XP → Level                  | Lv2 = 100 · Lv3 = 250 · Lv4 = 500 · Lv5 = 1000 · mỗi cấp sau ×2                                                                                                                        | `xp.level_thresholds`                                             |
| D2  | `xp_reward` mỗi màn             | EASY 20 · MEDIUM 40 · HARD 60 · EXAM 50                                                                                                                                                | `xp.stage_reward` → ghi vào `quizzes.xp_reward` khi tạo màn       |
| D3  | Thời gian EXAM                  | Mặc định **1 phút/câu**, người dùng chỉnh được khi tạo                                                                                                                                 | `game.exam_minutes_per_question` → `quizzes.time_limit_minutes`   |
| D4  | Quota AI mỗi user               | **30** câu hỏi/ngày · **10** lần tạo Game/Practice/ngày; cảnh báo quỹ 70/90/100%                                                                                                       | `quota.chat_per_day`, `quota.game_per_day`, `quota.budget_alerts` |
| D5  | Quiz accuracy (F30)             | Số câu đúng / tổng số câu đã làm, **chỉ tính lần làm đầu**                                                                                                                             | Tính từ `quiz_answers` + `quiz_attempts.is_xp_rewarded`           |
| D6  | Số câu tối đa (EXAM/Practice)   | **N ≤ 20**                                                                                                                                                                             | `game.max_questions`                                              |
| —   | Model AI                        | Gemini (chính) / OpenAI (dự phòng), model cụ thể chốt ngày triển khai                                                                                                                  | `ai.primary_model`, `ai.fallback_model`                           |
| D7  | 2FA (F43)                       | **TOTP** qua ứng dụng Authenticator (Supabase Auth MFA)                                                                                                                                | Supabase Auth                                                     |
| D8  | Mã hóa dữ liệu offline (F44)    | Room mã hóa toàn bộ bằng **SQLCipher**; token trong Android Keystore                                                                                                                   | Mobile App                                                        |
| D9  | Loại tệp upload (F07)           | **JPG / PNG / PDF**, < 5 MiB, kiểm MIME                                                                                                                                                | Mobile App + Backend                                              |
| D10 | Đăng xuất / quên mật khẩu (F02) | Có — dùng chức năng sẵn của Supabase Auth (email đặt lại mật khẩu)                                                                                                                     | Supabase Auth                                                     |
| D11 | Review time (F31)               | Tổng thời gian các lần **làm lại** quiz: `SUM(completed_at − started_at)` của `quiz_attempts` có `is_xp_rewarded = false`                                                              | Tính khi đọc (không thêm cột)                                     |
| D12 | Leaderboard (F37)               | Chỉ bảng xếp hạng **toàn cầu** theo XP **tuần** (`SUM(xp_ledger.xp_amount)` từ thứ Hai đến Chủ nhật), hiển thị top 50 + thứ hạng của chính user; bảng xếp hạng bạn bè để giai đoạn sau | `leaderboard.top_n` (= 50)                                        |

---

> **Kết thúc Phần 1 (Mục 1–3, kèm 3.8 Cơ chế Game & Luyện tập, 3.9 Tham số hệ thống).** Nội dung đã đồng bộ với bộ sơ đồ `ERD_UML/` (ERD, class, use case, sequence 04–08, activity 10–12). Bước tiếp theo đề xuất: **Mục 4 — Use Case** (use case diagram tổng + theo nhóm chức năng + bảng đặc tả use case chính). Bạn duyệt phần này rồi tôi làm tiếp.
