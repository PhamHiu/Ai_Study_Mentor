# CƠ SỞ DỮ LIỆU — AI STUDY MENTOR

| | |
|---|---|
| **Căn cứ** | `06_Cau_Truc_Android_MVVM.md` Mục 6 (Room) · `05_Cau_Truc_Backend_WebAdmin.md` Mục 5 (PostgreSQL, API v3) |
| **Kiến trúc** | App-first: **Room là bản chính**, PostgreSQL là **bản sao lưu** + số liệu cho Admin |

---

## 1. App — Room (17 bảng, mã hóa SQLCipher)

Chỉ chứa dữ liệu **của user đang đăng nhập**. Tên bảng / cột theo ERD (`snake_case`).

| # | Bảng | Khóa | Cột |
|---|---|---|---|
| 1 | `users` | `user_uid` (id Supabase Auth) | email, display_name, education_level, explanation_style, subjects, url_avt, total_xp, level, current_streak, longest_streak, updated_at, row_version |
| 2 | `conversations` | `local_id` · `uid` U | title, subject, is_favorite, created_at, updated_at, row_version, duplicate_of_local_id |
| 3 | `messages` | `local_id` · `uid` U | conversation_local_id FK, sender, content, image_url, bookmark, request_id, request_state, created_at, row_version, local_attachment_uri |
| 4 | `conversation_summary` | `conversation_local_id` FK | summary, updated_at |
| 5 | `games` | `local_id` · `uid` U | conversation_local_id, game_mode, topic, created_at |
| 6 | `quizzes` | `local_id` · `uid` U | game_local_id FK, title, total_points, time_limit_minutes, difficulty_quizzes, xp_reward, created_at |
| 7 | `questions` | `local_id` · `uid` U | quiz_local_id FK, question_text, question_type, option_a–d, correct_answer, accepted_answers, explanation, difficulty_questions, points, position |
| 8 | `quiz_attempts` | `local_id` · `uid` U | quiz_local_id FK, status, score, is_xp_rewarded, request_id (= uid), started_at, completed_at, row_version, xp_earned |
| 9 | `quiz_answers` | `local_id` | attempt_local_id FK, question_local_id, selected_answer, is_correct, points_earned, need_remember |
| 10 | `xp_ledger` | `local_id` · `uid` U | source_type, source_ref_uid, xp_amount, created_at |
| 11 | `level_rewards` | `reward_id` (id server) | level_required, reward_name, description, reward_type, reward_value |
| 12 | `user_level_rewards` | `local_id` · `uid` U | reward_id U, status, unlocked_at, claimed_at, row_version |
| 13 | `ai_usage_logs` | `local_id` · `uid` U | feature, provider, model, input_tokens, output_tokens, status, error_message, created_at |
| 14 | `app_settings` | `setting_key` | setting_value, updated_at (có khóa `config.version`) |
| 15 | `notifications` | `uid` (server sinh) | type, title, body, is_read, sent_at, created_at, row_version |
| 16 | `feedback` | `local_id` · `uid` U | category, content, status, admin_note, created_at, updated_at |
| 17 | `outbox` | `local_id` · U(`entity`, `entity_uid`) | entity, entity_uid, queued_version, status (PENDING/SYNCING/FAILED), retry_count, last_error, created_at, updated_at |

- `row_version` chỉ có ở bảng sửa được; bảng chỉ thêm gửi `rowVersion = 1`.
- Ngoài Room: `SecureStorage` giữ `owner_uid`, `pull_cursor.<loại>`, `last_sync_at`, `last_sync_error`, FCM token chờ gửi.

---

## 2. Server — PostgreSQL (16 bảng nghiệp vụ + 1 bảng cấu hình AI + 1 bảng nhật ký)

Chứa dữ liệu **mọi user**. **+5** = thêm 5 cột đồng bộ `uid` U · `row_version` · `sync_seq` · `is_deleted` · `deleted_at` (thời điểm xóa mềm, chỉ server dùng cho `SyncPurgeJob`).

| # | Bảng | Khóa | Cột | Đồng bộ |
|---|---|---|---|---|
| 1 | `users` | `user_id` bigserial | email U, auth_user_id U, display_name, role, education_level, birth_date, url_avt, is_minor, consent_status, explanation_style, subjects, total_xp, level, current_streak, longest_streak, fcm_token, status, created_at, updated_at | row_version, sync_seq (`auth_user_id` là uid) |
| 2 | `conversations` | `conversation_id` | user_id FK, title, subject, is_favorite, created_at, updated_at | +5 |
| 3 | `messages` | `message_id` | conversation_id FK, sender, content, image_url, bookmark, request_id, request_state, created_at | +5 |
| 4 | `conversation_summary` | `conversation_id` FK | summary, updated_at | đi kèm `conversations` |
| 5 | `games` | `game_id` | user_id FK, conversation_id FK, game_mode, topic, created_at | +5 |
| 6 | `quizzes` | `quiz_id` | user_id FK, game_id FK, title, total_points, time_limit_minutes, difficulty_quizzes, xp_reward, created_at | chỉ `uid` |
| 7 | `questions` | `question_id` | quiz_id FK, question_text, question_type, option_a–d, correct_answer, accepted_answers, explanation, difficulty_questions, points, position | chỉ `uid` |
| 8 | `quiz_attempts` | `attempt_id` | quiz_id FK, user_id FK, status, score, is_xp_rewarded, request_id, started_at, completed_at | +5 |
| 9 | `quiz_answers` | `answer_id` | attempt_id FK, question_id FK, selected_answer, is_correct, points_earned, need_remember | đi kèm `quiz_attempts` |
| 10 | `xp_ledger` | `id` | user_id FK, source_type, source_ref_uid, xp_amount, created_at | +5 |
| 11 | `level_rewards` | `reward_id` | level_required, reward_name, description, reward_type, reward_value, quantity_remaining, created_at | qua `GET /config` |
| 12 | `user_level_rewards` | `id` · U(user_id, reward_id) | user_id FK, reward_id FK, status, unlocked_at, claimed_at | +5 |
| 13 | `notifications` | `notification_id` | user_id FK, created_by_admin FK, type, title, body, is_read, status, scheduled_at, sent_at, created_at | +5 (server sinh uid) |
| 14 | `ai_usage_logs` | `id` | user_id FK, **model_id FK?** (→ `ai_models`, SET NULL), feature, provider, model, input_tokens, output_tokens, cost_usd, status, error_message, created_at | +5 |
| 15 | `feedback` | `id` | user_id FK, category, content, status, admin_note, created_at, updated_at | +5 |
| 16 | `app_settings` | `setting_key` | setting_value, description, updated_by FK, updated_at | qua `GET /config` |
| 17 | `ai_models` | `model_id` · U(provider, model) | provider varchar(20), model varchar(60), base_url varchar(500), api_key text, input_price_per_1m numeric(10,4), output_price_per_1m numeric(10,4) | Không đồng bộ — Admin quản lý; server dùng để ghép `ai.<vị trí>_base_url` / `_api_key` cho `GET /config` và tính `cost_usd` |
| 18 | `sync_logs` | `id` | user_id FK, item_count, applied_count, ignored_count, retry_count, rejected_count, errors (jsonb: entity, uid, status, errorCode của mục `RETRY` / `REJECTED`), http_status, duration_ms, created_at | Không đồng bộ — nhật ký push cho Admin xem, giữ 30 ngày |

**Đối tượng kỹ thuật** (`Scripts/03_sync_seq.sql`): sequence `sync_seq` + trigger gán `sync_seq` mỗi lần ghi · sequence `config_version_seq` + trigger tự tăng `config.version` khi `app_settings` / `level_rewards` / `ai_models` đổi · chỉ mục `(user_id, sync_seq)` ở bảng đồng bộ, `(user_id, created_at)` ở `sync_logs`. **Không còn** bảng `sync_requests`: chặn ghi trùng bằng `uid` + `row_version`, `sync_logs` chỉ để xem.

---

## 3. Khác biệt giữa App và Server

| Điểm | App (Room) | Server (PostgreSQL) |
|---|---|---|
| Vai trò | Bản chính | Bản sao lưu, số liệu Admin |
| Phạm vi | 1 user đang đăng nhập | Mọi user |
| Số bảng | 17 = 16 nghiệp vụ + `outbox` | 18 = 16 nghiệp vụ + `ai_models` + `sync_logs` |
| Bảng chỉ có ở một bên | `outbox` (hàng đợi chờ backup) | `ai_models` (model + nhà cung cấp AI, giá token) · `sync_logs` (nhật ký push cho Admin) |
| Khóa chính | `local_id` tự tăng + `uid` | `id` bigserial + `uid` (chỉ để khớp với app) |
| Khóa ngoại | Trỏ `local_id`; không có `user_id` ở bảng con | Trỏ `id` server; có `user_id`. App gửi `…Uid`, server tra ra `id` |
| `users` | PK `user_uid` | PK `user_id`; `auth_user_id` là uid |
| Cột chỉ có ở app | `duplicate_of_local_id` · `local_attachment_uri` · `xp_earned` | — |
| Cột chỉ có ở server | — | `sync_seq`, `is_deleted`, `deleted_at` · `users`: role, status, fcm_token, birth_date, is_minor, consent_status, created_at · `ai_usage_logs.cost_usd`, `model_id` · `level_rewards`: quantity_remaining, created_at · `notifications`: created_by_admin, status, scheduled_at · `app_settings`: description, updated_by |
| `quiz_answers` → câu hỏi | `question_local_id` (không khóa ngoại cứng) | `question_id` FK |
| Đánh dấu thay đổi | `row_version` +1 khi sửa + dòng `outbox` | `sync_seq` do trigger gán; chỉ ghi khi `rowVersion` lớn hơn |
| Xóa | Xóa thật + tombstone Outbox (pull nhận `deleted = true` thì xóa) | Xóa mềm `is_deleted` + `deleted_at`; `SyncPurgeJob` xóa thật sau 30 ngày (`11` Mục 3.7) |
| Dữ liệu tải về | `notifications`: chỉ `sent` · `ai_usage_logs`: 2 ngày gần nhất | Lưu đủ |
| Kiểu dữ liệu | `timestamptz` → `Long` (epoch ms UTC) · `jsonb` → `String` JSON · `numeric` → `Double` · `uuid` → `String` | Kiểu gốc PostgreSQL |
| Bảo mật | Mã hóa toàn DB bằng SQLCipher | Supabase, lọc theo `CurrentUserId` |
