# ĐỒNG BỘ DỮ LIỆU — THIẾT KẾ VÀ GIẢI PHÁP (10 TIÊU CHÍ)

| | |
|---|---|
| **Dùng khi** | Làm bất kỳ phần nào ghi / sửa / xóa dữ liệu cần backup, hoặc phần đồng bộ: Outbox, `SyncWorker`, `SyncRepositoryImpl`, `*SyncHandler` (app + server), `SyncService`, trạng thái đồng bộ, bảo mật API đồng bộ |
| **Phạm vi** | App Android (Room, WorkManager) + Server (ASP.NET Core, PostgreSQL Supabase) |
| **Giữ nguyên** | 5 endpoint · bảng / cột / index / migration (Room + PostgreSQL) · tên và field DTO. Ngoại lệ đã duyệt (chỉ server, app không đổi): cột `deleted_at` ở các bảng đồng bộ (3.7) · bảng `ai_models` + cột `ai_usage_logs.model_id` (`10` Mục 2) |
| **Trạng thái** | ⚠️ **QUAN TRỌNG** — đã duyệt, là tài liệu gốc cho mọi việc đồng bộ |

---

## 1. Tổng quan 10 tiêu chí

| # | Tiêu chí | Đạt khi | Cách đạt (tóm tắt) | Làm ở |
|---|---|---|---|---|
| 1 | Data Consistency | 2 máy cùng tài khoản luôn về cùng dữ liệu | Pull áp dụng theo `uid` + `rowVersion`; server "chạm" bản ghi khi trả `IGNORED` (D1) | App + Server |
| 2 | Conflict Resolution | 2 máy cùng sửa ⇒ bản lên server trước thắng; field một chiều không mất | Gộp version khi chưa gửi (D2); server gộp field một chiều (D3) | App + Server |
| 3 | Offline Support | Mọi thao tác chạy khi mất mạng (trừ AI, xếp hạng) | Ghi Room + Outbox trước, `SyncWorker` gửi sau | App |
| 4 | Retry Mechanism | Lỗi tạm tự gửi lại; lỗi dữ liệu chờ người dùng | Backoff WorkManager, `retryCount`, tự gửi lại `FAILED` do lỗi tạm sau 24 giờ (D6) | App |
| 5 | Idempotency | Gửi lại bao nhiêu lần cũng không trùng | `uid` + snapshot + `rowVersion`; server chỉ ghi khi version lớn hơn | App + Server |
| 6 | Data Versioning | Bản cũ không đè bản mới; mọi lần sửa đều được gửi | `row_version` ở bảng sửa được; sửa bảng con thì tăng version bảng cha (D4) | App + Server |
| 7 | Deletion Sync | Xóa ở 1 máy ⇒ server và máy khác xóa theo, không "sống lại" | Xóa đi qua Outbox (tombstone), server xóa mềm cả bản ghi con (D5) | App + Server |
| 8 | Security | Chỉ chủ dữ liệu đọc / ghi; giá trị vô lý bị chặn; không bị spam | JWT + lọc theo user; RLS, quyền bucket, kiểm tra giới hạn, rate limit (D7) | Server + Supabase |
| 9 | Sync Status | Người dùng biết: đang đồng bộ, số mục chờ / lỗi, lần cuối, lỗi gần nhất | Trạng thái từng bản ghi từ Outbox + trạng thái cả lượt (D8) | App |
| 10 | Performance | Lượt không có gì mới chỉ 1 request; không truyền / ghi thừa | `latestSeq`, chia lô, nén gzip, bỏ ghi trùng khi pull (D9) | App + Server |

**Thứ tự triển khai:** D1, D5 (server) ⇒ D2, D4, D5 (app) ⇒ D7a, D7b (trước khi phát hành) ⇒ D3, D6, D7c, D7d, D8, D9.

---

## 2. Kiến thức cơ sở

### 2.1 Mô hình App-first

```
Thao tác ──► Room (bản CHÍNH) + 1 dòng outbox ──► UI đọc Room (Flow) ──► xong ngay
                                   │
                    SyncScheduler.enqueue() ──► WorkManager (khi có mạng) ──► SyncWorker
                                                       │
                     GET /config  ◄────────────────────┤  cấu hình + latestSeq
                     POST /sync/push ◄─────────────────┤  backup (≤ 100 mục / lô)
                     GET /sync/pull ◄──────────────────┘  khôi phục, dữ liệu mới (≤ 200 mục / trang)
                                   │
                           Server ──► PostgreSQL (bản SAO LƯU)
```

- Server **tin dữ liệu app**: không gọi AI, không chấm lại, không tính lại XP. Chỉ tự tính `cost_usd` và `users.total_xp = SUM(xp_ledger)`.
- **10 loại dữ liệu** (`entity`), đi theo thứ tự **cha → con** cả khi push lẫn pull:
  `profile → conversation → message → game → attempt → xp → ai_usage → user_reward → notification → feedback`.
- Gói đi kèm cha: `conversation` + `conversation_summary` · `game` + `quizzes` + `questions` · `attempt` + `quiz_answers`.
- **Field server sở hữu** (app gửi lên thì server bỏ qua): `users.email, role, status, total_xp` · `feedback.status, admin_note` · mọi field `notifications` trừ `is_read` · `ai_usage_logs.cost_usd`, `model_id` (server tra `provider` + `model` trong bảng `ai_models`).

### 2.2 Định danh và đánh dấu thay đổi

| Cột | Ở đâu | Ý nghĩa |
|---|---|---|
| `uid` | App + Server | UUID sinh **lúc tạo** (app sinh cho dữ liệu user, server sinh cho thông báo). Không bao giờ đổi. Bản ghi con trỏ tới cha bằng `…Uid` |
| `local_id` | App | Khóa tự tăng trong Room, chỉ dùng cho khóa ngoại cục bộ |
| `row_version` | App + Server | Số phiên bản của bản ghi sửa được (`users`, `conversations`, `messages`, `quiz_attempts`, `user_level_rewards`, `notifications`). Bảng chỉ thêm luôn gửi `1` |
| `sync_seq` | Server | Số thứ tự toàn cục, **trigger** gán mỗi lần INSERT / UPDATE. Pull đọc theo con trỏ `after` |
| `is_deleted` | Server | Xóa mềm. App xóa thật khi pull nhận `deleted = true` |
| `deleted_at` | Server | Thời điểm xóa mềm (NULL = chưa xóa). Chỉ dùng cho `SyncPurgeJob` (3.7); không có trong DTO, không có ở Room |

- Bảng con đi kèm cha (`conversation_summary`, `quiz_answers`) không có cột đồng bộ riêng. `quizzes`, `questions` chỉ cần `uid` (đi trong gói `game`, không sửa sau khi tạo).

### 2.3 Bảng và kho dùng cho đồng bộ ở app

**Bảng `outbox`** — hàng chờ backup, **1 dòng / bản ghi** (`UNIQUE(entity, entity_uid)`). Dòng chỉ nói "bản ghi nào cần gửi"; nội dung đọc từ Room **lúc gửi**.

| Cột | Ý nghĩa |
|---|---|
| `entity`, `entity_uid` | Loại + `uid` của bản ghi |
| `queued_version` | `row_version` mới nhất cần gửi |
| `status` | `PENDING` → `SYNCING` → (gửi xong: **xóa dòng**) hoặc `FAILED` |
| `retry_count`, `last_error` | Số lần thử khi server lỗi; lỗi gần nhất (`NETWORK`, `SERVER_ERROR`, `PARENT_MISSING`, `VALIDATION_ERROR`, `FORBIDDEN`) |
| `created_at`, `updated_at` | Thứ tự gửi trong cùng loại; mốc để tự gửi lại |

- Ghi Outbox **chỉ** qua `outboxDao.enqueue(entity, uid, version)`, gọi **trong cùng** `db.withTransaction { }` với lệnh ghi dữ liệu, sau đó `syncScheduler.enqueue()`.
- Không còn dòng Outbox = "Đã đồng bộ".

**`messages.request_state`** — câu hỏi chờ AI (độc lập với Outbox): `RECEIVED` → `PROCESSING` → `COMPLETED` | `FAILED`.

**`SecureStorage`** (ngoài Room, mã hóa Keystore):

| Khóa | Ý nghĩa |
|---|---|
| `owner_uid` | User đang sở hữu dữ liệu trong Room |
| `pull_cursor.<entity>` | `nextAfter` của lần pull trước, mỗi loại 1 con trỏ |
| `last_sync_at` | Lần đồng bộ thành công gần nhất |
| `last_sync_error` | Lỗi của lượt gần nhất (D8) |

### 2.4 Bảng và cơ chế ở server

- Mỗi bảng đồng bộ có thêm 5 cột `uid UNIQUE`, `row_version`, `sync_seq`, `is_deleted`, `deleted_at` + chỉ mục `(user_id, sync_seq)`.
- `Scripts/03_sync_seq.sql`: sequence `sync_seq` + trigger `BEFORE INSERT OR UPDATE ⇒ NEW.sync_seq := nextval('sync_seq')`. Code C# không tự gán.
- **Khóa theo user:** mọi lệnh ghi vào dữ liệu của 1 user (push, Admin sửa phản hồi, gửi thông báo) chạy qua `unitOfWork.ExecuteForUserAsync(userId, action)` = transaction + `pg_advisory_xact_lock(userId)`. Lý do: `sync_seq` cấp lúc **ghi**, không phải lúc commit; 2 transaction của cùng user chạy song song thì bản lấy seq nhỏ có thể commit sau ⇒ app đã pull qua seq lớn hơn và bỏ sót mãi. Khóa theo user ⇒ ghi lần lượt, `sync_seq` tăng đúng thứ tự commit. Admin gửi thông báo cho nhiều user ⇒ mỗi user 1 transaction ngắn, không khóa nhiều user cùng lúc.
- **Bảng `sync_logs`** — nhật ký push, chỉ để Admin xem (không chặn trùng): `user_id`, `item_count`, `applied_count`, `ignored_count`, `retry_count`, `rejected_count`, `errors` (jsonb: mục `RETRY` / `REJECTED` kèm `errorCode`), `http_status`, `duration_ms`, `created_at`. Ghi 1 dòng / request trong transaction riêng; giữ 30 ngày (`SyncLogCleanupJob`).
- **Dọn dấu xóa:** `SyncPurgeJob` (Hangfire, mỗi ngày) xóa thật bản ghi có `deleted_at` cũ hơn **30 ngày** (`TOMBSTONE_DAYS`), chi tiết ở 3.7.

### 2.5 WorkManager — `SyncScheduler` và `SyncWorker`

```kotlin
// unique work "sync": mỗi lúc chỉ 1 worker; đang chạy thì xếp thêm 1 lượt sau (không bỏ sót thay đổi mới)
OneTimeWorkRequestBuilder<SyncWorker>()
    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
WorkManager.enqueueUniqueWork("sync", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
```

**Gọi `enqueue()` khi:** vừa ghi Outbox · có câu hỏi `RECEIVED` · đăng nhập xong · FCM token mới / nhận push · mở app · kéo làm mới / "Đồng bộ ngay". Mất mạng rồi có lại ⇒ WorkManager tự chạy.

**`SyncWorker.doWork()` — 7 bước:**

| Bước | Việc |
|---|---|
| 0. Dọn | `SYNCING` ⇒ `PENDING` (lượt trước bị tắt) · tin nhắn `PROCESSING` treo ⇒ `RECEIVED` · `FAILED` do lỗi tạm quá 24 giờ ⇒ `PENDING` (D6) |
| 1. Cấu hình | `GET /config?version=` ⇒ đổi thì ghi `app_settings` + `level_rewards`; giữ `latestSeq` cho bước 5. 403 ⇒ về đăng nhập, **giữ Room**, dừng |
| 2. FCM | `PUT /me/fcm-token` nếu có token chờ |
| 3. Hỏi AI | Mỗi tin nhắn `RECEIVED` ⇒ gọi AI trực tiếp (đặt trước push để câu trả lời được backup ngay lượt này). Chưa có khóa AI (chưa tải được cấu hình) ⇒ giữ `RECEIVED`. Câu đầu kèm ảnh / PDF chưa kiểm tra trùng ⇒ kiểm tra trước; trùng ⇒ lưu `duplicate_of_local_id`, dừng hội thoại đó (popup hiện khi user mở) |
| 4. Push | Tin nhắn có tệp mà chưa có `image_url` ⇒ upload Storage `<authUid>/<uid>.<đuôi>` (`upsert = true`), lỗi ⇒ để dòng đó `PENDING` ⇒ lấy ≤ 100 dòng `PENDING` theo thứ tự cha → con rồi `created_at` ⇒ `SYNCING` ⇒ `handler.loadChange(uid)` dựng snapshot (không còn bản ghi ⇒ gửi xóa, xem 3.7) ⇒ `POST /sync/push` ⇒ xử lý kết quả từng mục; lặp tới khi hết `PENDING` hoặc chỉ còn mục `RETRY` |
| 5. Pull | `last_sync_at` cũ hơn `TOMBSTONE_DAYS` ⇒ **tải lại toàn bộ + đối chiếu** (3.7). Còn lại: từng loại cha → con, **bỏ qua** loại có `latestSeq ≤ pull_cursor` ⇒ `GET /sync/pull` ⇒ áp dụng cả trang trong 1 transaction ⇒ lưu con trỏ |
| 6. Kết thúc | Pull xong (kể cả push còn mục `RETRY`) ⇒ lưu `last_sync_at`. Lượt có lỗi ⇒ `last_sync_error` = mã lỗi của bước lỗi (`NETWORK`, `ACCOUNT_LOCKED`, `UNAUTHORIZED`, `SERVER_ERROR`); xong hết ⇒ xóa ⇒ `Result.success()` hoặc `Result.retry()` (backoff). Bước 0–2, 4–6 nằm ở `ISyncRepository.runSync()` (trả `SyncOutcome`); bước 3 ở `SyncWorker` |

### 2.6 Khung API đồng bộ

```json
// POST /api/v1/sync/push — tối đa 100 mục, cha trước con
{ "changes": [ { "entity": "message", "uid": "9a77…", "rowVersion": 2, "deleted": false,
                 "data": { "conversationUid": "4f1c…", "content": "…", "bookmark": true } } ] }
// Response.data — 1 kết quả / mục (HTTP 200 kể cả khi có mục lỗi)
{ "results": [ { "entity": "message", "uid": "9a77…", "status": "APPLIED", "errorCode": null } ] }

// GET /api/v1/sync/pull?entity=message&after=1520&limit=200
{ "items": [ { "uid": "9a77…", "rowVersion": 2, "deleted": false, "seq": 1533, "data": { … } } ],
  "nextAfter": 1533, "hasMore": false }
```

| `status` push | Nghĩa | App làm |
|---|---|---|
| `APPLIED` | Đã thêm / cập nhật | `deleteIfSent(id, versionĐãGửi)`; trả 0 (vừa sửa tiếp) ⇒ về `PENDING` |
| `IGNORED` | Server đã có bản bằng / mới hơn | Như `APPLIED` |
| `RETRY` | Lỗi tạm: `PARENT_MISSING`, `SERVER_ERROR` | `PENDING`, `retry_count + 1` |
| `REJECTED` | `VALIDATION_ERROR`, `FORBIDDEN` | `FAILED`, hiện "Báo lỗi" |

- Pull trả bản ghi của user có `sync_seq > after`, tăng dần, **gồm cả bản đã xóa**; `conversation`, `game`, `attempt` trả kèm bảng con. `notification`: chỉ bản đã gửi · `ai_usage`: 2 ngày gần nhất. Máy mới đăng nhập dùng `after = 0`; `hasMore = true` ⇒ gọi tiếp với `after = nextAfter`.
- HTTP: 400 sai khung (thiếu `changes`, quá 100 mục, `entity` sai) · 401 hết phiên · 403 bị khóa · **429** vượt rate limit · 500 lỗi server.

**Server xử lý push** (`SyncService.PushAsync`): kiểm khung ⇒ từng mục **theo thứ tự gửi**, **mỗi mục 1 transaction** qua `ExecuteForUserAsync` ⇒ kiểm tra `data` ⇒ `handler.ApplyAsync` ⇒ `SaveChangesAsync()` (trigger gán `sync_seq`). Lỗi không lường trước ở 1 mục ⇒ rollback riêng mục đó ⇒ `RETRY` + `SERVER_ERROR`, mục sau vẫn chạy. Nhận `xp` ⇒ cập nhật `users.total_xp = SUM(xp_ledger)` cùng transaction. Xong cả request (kể cả 400) ⇒ ghi 1 dòng `sync_logs`; ghi log lỗi thì chỉ ghi `ILogger`, vẫn trả kết quả.

**Server xử lý pull** (`handler.PullAsync`): `WHERE user_id = @userId AND sync_seq > @after ORDER BY sync_seq LIMIT @limit + 1` ⇒ trả `limit` dòng đầu · `nextAfter` = seq dòng cuối · `hasMore` = có dòng thứ `limit + 1`.

- Lọc riêng (`notification` chưa gửi, `ai_usage` cũ hơn 2 ngày) làm **sau** khi quét trang ⇒ `nextAfter` = seq dòng cuối **đã quét**, kể cả dòng bị lọc (trang có thể ít hơn `limit` mục). Lọc trong `WHERE` thì con trỏ app không bao giờ vượt `latestSeq` của `/config` ⇒ mỗi lượt thừa 1 pull rỗng (trái 3.10). Trang rỗng ⇒ `nextAfter = after`.
- Bảng con đọc theo lô cho cả trang (summary, quizzes + questions, answers) — không N+1.
- `game` có hội thoại đã xóa mềm ⇒ `conversationUid = null` (trả uid đã xóa thì app "chưa có cha" ⇒ dừng pull cả loại `game`, xem 3.1).

**DTO đồng bộ** (cùng tên, cùng field ở app `data/remote/dto/sync/` và server `DTOs/Sync/`):

```kotlin
SyncChangeDto(entity: String, uid: String, rowVersion: Int, deleted: Boolean = false, data: JsonElement)
SyncPushRequestDto(changes: List<SyncChangeDto>)
SyncChangeResultDto(entity: String, uid: String, status: String, errorCode: String? = null)
SyncPushResultDto(results: List<SyncChangeResultDto>)
SyncItemDto(uid: String, rowVersion: Int, deleted: Boolean = false, seq: Long, data: JsonElement)
SyncPullResponseDto(items: List<SyncItemDto>, nextAfter: Long, hasMore: Boolean)
```

Phần `data` của từng loại nằm ở `dto/record/` (app) và `DTOs/Records/` (server): `ProfileDto`, `ConversationDto`, `MessageDto`, `GameBundleDto`, `AttemptDto`, `XpEntryDto`, `AiUsageLogDto`, `UserRewardDto`, `NotificationDto`, `FeedbackDto`.

**Quy tắc JSON 2 bên.** App dùng `AppJson` (`ignoreUnknownKeys`, `explicitNulls = false`, `coerceInputValues`, không `encodeDefaults`), server dùng mặc định Web của ASP.NET. Hệ quả:

- **J1.** App không gửi field bằng giá trị mặc định (`false`, `0`, `"new"`, `[]`…), nên DTO server phải có cùng default. List rỗng là tham số nullable + `?? []`, không bao giờ null.
- **J2.** App không gửi field null: field nullable ở app thì nullable ở server.
- **J3.** App bỏ qua field lạ, nên server được trả thêm field.
- **J4.** Field app không nullable và không default thì server không bao giờ trả null.
- **J5.** Tên field là camelCase theo thuộc tính Kotlin, không dùng `@SerialName` hay `[JsonPropertyName]`.
- **J6.** Thời gian là chuỗi ISO 8601 UTC. Số thực app `Double` tương ứng `decimal` ở server.

Test hợp đồng `Server_Web_Ai_Study_Mentor.Tests/S2/M6_ContractTests.cs` đọc thẳng DTO Kotlin để tự kiểm tên, nullable, kiểu và default. Thêm DTO đồng bộ mới thì thêm 1 dòng cặp vào test đó.

### 2.7 Handler — 1 lớp / 1 loại dữ liệu (cả 2 bên)

```kotlin
// App: data/repository/sync/ — chỉ SyncRepositoryImpl dùng
interface ISyncHandler {
    val entity: String
    suspend fun loadChange(uid: String): SyncChangeDto?                              // PUSH: snapshot từ Room
    suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean   // PULL: false = chưa có cha
}
```
```csharp
// Server: Services/Sync/Handlers/ — SyncService gom theo Entity
public interface ISyncHandler {
    string Entity { get; }
    Task<SyncChangeResultDto> ApplyAsync(long userId, SyncChangeDto change, CancellationToken ct);
    Task<SyncPullResponseDto> PullAsync(long userId, long after, int limit, CancellationToken ct);
}
```

Server: lỗi dữ liệu trong `ApplyAsync` ⇒ ném `AppException` (`PARENT_MISSING` ⇒ `SyncService` trả `RETRY`; `FORBIDDEN`, `VALIDATION_ERROR` ⇒ `REJECTED`), nên handler chỉ trả `APPLIED` / `IGNORED`. Phần dùng chung: `SyncRules`, `SyncData` (đọc + kiểm `data`), `SyncRowRepository<T>`.

Thêm loại dữ liệu mới = thêm 1 handler mỗi bên + 1 dòng đăng ký DI. **Không** thêm endpoint, không sửa `SyncService` / `SyncRepositoryImpl`.

---

## 3. Giải pháp theo 10 tiêu chí

### 3.1 Data Consistency — 2 máy luôn về cùng dữ liệu

**Thiết kế — app áp dụng mỗi bản ghi pull về theo thứ tự:**

| Trường hợp | Làm gì |
|---|---|
| Máy chưa có `uid` | Thêm mới; tra `local_id` cha theo `…Uid`. Chưa có cha ⇒ **dừng loại này**, không lưu con trỏ, lượt sau lấy lại |
| Có, Outbox **còn dòng** | **Giữ bản máy** (sẽ được push); chỉ nhận field server sở hữu |
| Có, Outbox trống, `rowVersion` server **>** máy, hoặc **bằng nhưng khác nội dung** | Ghi đè bằng bản server, `row_version` máy = `rowVersion` server |
| Có, `rowVersion` server **<** máy | Bỏ qua |
| `deleted = true` | Xử lý theo 3.7 |

- Bảng cha (`conversations`, `games`, `quizzes`): **không dùng `OnConflictStrategy.REPLACE`** (xóa rồi chèn lại ⇒ `ON DELETE CASCADE` xóa mất con). Dùng `UPDATE` theo `uid`.
- Mỗi trang pull áp dụng trong **1 transaction**, commit xong mới lưu `pull_cursor`. Tắt app giữa chừng ⇒ lượt sau tải lại trang đó, áp dụng lại không sai.
- **Field server sở hữu** (nhận cả khi Outbox còn dòng): `feedback.status`, `adminNote` · `profile.email` · `notification`: mọi field trừ `isRead` (`isRead` một chiều). `profile.totalXp` không lấy từ pull.
- Sau khi nhận `xp`: tính lại `total_xp`, `level`, streak từ `xp_ledger`, và `quiz_attempts.xp_earned` (`AttemptDao.refreshXpEarnedFromLedger()` — `attempt` về trước `xp`). `app_settings`, `level_rewards` thay toàn bộ khi `GET /config` trả `changed: true`.

**Giải pháp D1 — server "chạm" bản ghi khi `IGNORED`:**
- **Vấn đề:** B giữ bản mình khi pull (Outbox còn dòng) nên con trỏ đi qua bản của A. B push ⇒ `IGNORED` (version bằng) ⇒ B xóa dòng Outbox ⇒ B không bao giờ nhận lại bản của A.
- **Cách làm** (`ApplyAsync`): bản ghi đã có, `rowVersion` gửi lên **≤** bản đang lưu ⇒ trả `IGNORED` **và** chạy
  `UPDATE <bảng> SET row_version = row_version WHERE id = @id;` ⇒ trigger cấp `sync_seq` mới ⇒ lượt pull sau B nhận lại bản server (Outbox đã trống ⇒ ghi đè).
- Chạy trong `ExecuteForUserAsync`. `conversation`, `game`, `attempt` chỉ chạm bảng cha.

**Kiểm tra:** A, B cùng sửa `title` khi offline, A lên trước ⇒ sau ≤ 2 lượt cả 2 máy hiện title của A.

### 3.2 Conflict Resolution — bản lên server trước thắng

**Thiết kế:** server chỉ ghi khi `rowVersion` gửi lên **lớn hơn** bản đang lưu, và chỉ ghi **field app sở hữu**. Field server sở hữu (`feedback.status`, `admin_note`, nội dung thông báo…) luôn lấy từ server.

**Giải pháp D2 — gộp version khi chưa gửi** (app, lúc sửa bản ghi):
- **Vấn đề:** mỗi lần sửa `+1` ⇒ máy sửa offline 5 lần thắng máy sửa 1 lần dù máy kia sửa sau.
- **Cách làm:** Repository, trong transaction: đọc dòng Outbox của bản ghi ⇒ quyết định version ⇒ ghi bản ghi ⇒ `enqueue`. Mọi chỗ sửa gọi **`outboxDao.nextVersion(entity, uid, rowVersion)`** (luật thuần `OutboxVersion.next`) — không tự `+1`; đọc bản ghi, `nextVersion`, ghi và `enqueue` phải **cùng 1 `db.withTransaction`** (đọc ngoài ⇒ `SyncWorker` đổi dòng sang `SYNCING` ở giữa ⇒ giữ version sai ⇒ `deleteIfSent` xóa mất bản sửa mới). Chỉ dấu xóa (D5) mới `row_version + 1`. Test JVM `SyncVersionGuardTest` chặn tự `+1` ngoài dấu xóa.

| Dòng Outbox của bản ghi | `row_version` |
|---|---|
| Không có · đang `SYNCING` · `last_error ≠ null` (đã từng gửi) | **+1** |
| `PENDING` và `last_error = null` (bản hiện tại chưa gửi lần nào) | **Giữ nguyên** |

- Lỗi mạng đưa `SYNCING` về `PENDING` thì ghi `last_error = "NETWORK"` (bản đó có thể đã tới server). `enqueue` xóa `last_error` khi tăng version.
- Kết quả: cả đợt offline chỉ tạo **1 version mới** ⇒ "bản lên server trước thắng"; máy thua nhận lại bản thắng nhờ D1.

**Giải pháp D3 — gộp field một chiều** (server, không so version):

| `entity` | Field | Server ghi |
|---|---|---|
| `notification` | `isRead` | `stored OR sent` |
| `user_reward` | `status`, `claimedAt` | Bậc cao hơn (`unclaimed < claimed`, giá trị `AppConstants.RewardStatus` của app); `claimedAt` lấy bản có giá trị |

Gộp xong server **luôn chạm** bản ghi (D1): gộp có thể không đổi field nào (vd máy gửi `isRead = false`) ⇒ không có `sync_seq` mới ⇒ máy gửi không bao giờ pull lại bản đúng.

**Cùng 1 reward, 2 `uid`** (A và B cùng lên cấp khi offline, mỗi máy tạo 1 dòng `user_level_rewards` với `uid` riêng; cả Room lẫn server UNIQUE theo reward):
- Server: không thấy `uid` ⇒ tìm theo (`user_id`, `rewardId`) ⇒ có dòng khác `uid` ⇒ gộp D3 vào dòng đó, `row_version = max`, trả `APPLIED` (không tạo dòng mới).
- App, khi pull `user_reward`: khớp theo `rewardId`; máy đang giữ `uid` khác ⇒ thay bằng `uid` server, gộp D3 với bản máy, xóa dòng Outbox của `uid` cũ (nếu bản máy cao hơn thì enqueue lại theo `uid` mới).

**Kiểm tra:** B sửa 5 lần offline, A sửa 1 lần và lên trước ⇒ A thắng · A đọc thông báo, B chưa đọc nhưng version cao hơn ⇒ server vẫn `isRead = true` · A, B cùng mở reward 1 khi offline ⇒ server 1 dòng, sau 1 lượt pull cả 2 máy cùng `uid`.

### 3.3 Offline Support — dùng được khi mất mạng

**Thiết kế:**
- Mọi thao tác ghi **Room + Outbox trong 1 transaction** rồi xong ngay; UI đọc Room qua `Flow`. App tắt giữa chừng thì cả 2 cùng không được ghi.
- Câu hỏi soạn khi offline lưu `RECEIVED`, hiện "Sẽ gửi khi có mạng"; `SyncWorker` gọi AI khi có mạng. Chỉ AI và bảng xếp hạng cần mạng.
- **Không mất dữ liệu khi đổi phiên** (Room chỉ bị xóa ở 2 chỗ, luôn hỏi người dùng trước):

| Tình huống | App làm |
|---|---|
| Đăng nhập (cần mạng) | Supabase Auth (+ 2FA) ⇒ kiểm tra `owner_uid` (dòng dưới) ⇒ hồ sơ máy **chưa có cấp học** (máy mới / cài lại) ⇒ `loadAfterLogin()` = `GET /config` bản đủ + pull `profile` (lỗi mạng ⇒ dùng bản đang có / mặc định, vẫn vào app; bị khóa ⇒ đăng xuất) ⇒ vào màn hình ⇒ `requestSync()` khôi phục các loại còn lại ở nền. Mở app khi hồ sơ đã đủ ⇒ không chờ mạng, chỉ `requestSync()` (`GetStartDestinationUseCase`) |
| Đăng nhập user **khác** `owner_uid` | Còn dòng Outbox ⇒ hỏi "Còn N mục chưa sao lưu của tài khoản khác, tiếp tục sẽ xóa". Đồng ý ⇒ **xóa con trỏ pull trước, `clearAllTables()` sau**, lưu `owner_uid` mới |
| Bấm "Đăng xuất" | Còn dòng Outbox ⇒ đồng bộ ngay; vẫn còn ⇒ hỏi "Còn N mục chưa sao lưu sẽ mất" ⇒ đồng ý mới xóa (cùng thứ tự trên) |
| Hết phiên (401) · bị khóa (403) | Về màn đăng nhập, **giữ Room và Outbox**; đăng nhập lại đúng user ⇒ đồng bộ tiếp |
| Gỡ app / đổi máy | Đã backup ⇒ về lại qua pull khi đăng nhập. Chưa backup ⇒ mất (giới hạn của offline-first) ⇒ Home luôn hiện số mục chờ |

- Thứ tự "xóa con trỏ trước": tắt app giữa 2 bước thì con trỏ đã về 0 ⇒ lần sau tải lại đủ.

**Kiểm tra:** tắt mạng, chat, làm bài, sửa hồ sơ, rồi bật mạng ⇒ mọi thay đổi lên server, Outbox trống.

### 3.4 Retry Mechanism — tự gửi lại đúng loại lỗi

**Thiết kế:**

| Lỗi | Outbox | Worker |
|---|---|---|
| Mất mạng · HTTP 429 | `SYNCING` ⇒ `PENDING`, `last_error = NETWORK`, **không** tăng `retry_count` | `Result.retry()` (backoff 30 giây, tăng dần) |
| 5xx · `RETRY` | `PENDING`, `retry_count + 1`; vượt `MAX_RETRY = 5` ⇒ `FAILED` | `Result.retry()` |
| `REJECTED` | `FAILED` + `last_error` | Không tự gửi lại |
| 401 | Giữ nguyên | Về đăng nhập, `Result.success()` |

**Giải pháp D6 — tự gửi lại `FAILED` do lỗi tạm:**
- Bước 0 (Dọn): dòng `FAILED` có `last_error` ∈ `SERVER_ERROR`, `PARENT_MISSING`, `NETWORK` và `updated_at` cũ hơn **24 giờ** ⇒ `PENDING`, `retry_count = 0`.
- `VALIDATION_ERROR`, `FORBIDDEN` (dữ liệu sai) ⇒ chỉ gửi lại khi người dùng bấm "Thử lại".
- Bấm "Thử lại" dòng cha ⇒ đưa luôn các dòng con `FAILED` do `PARENT_MISSING` về `PENDING`. Câu hỏi AI `FAILED` ⇒ gọi lại AI.
- **Đã làm (A4):** nút "Thử lại" ở dòng "Đồng bộ & ngoại tuyến" (màn Cá nhân, chỉ hiện khi có mục lỗi) ⇒ `RetrySyncUseCase` ⇒ `OutboxDao.retryFailed()` đưa **mọi** dòng `FAILED` (kể cả lỗi dữ liệu và con `PARENT_MISSING`) về `PENDING`, `retry_count = 0`, **giữ `last_error`** (D2 vẫn +1 khi sửa tiếp) ⇒ `requestSync()`. Câu hỏi AI `FAILED` vẫn gửi lại ở màn chat.

**Kiểm tra:** server trả 500 sáu lần liên tiếp ⇒ dòng `FAILED`; sau 24 giờ hoặc bấm "Thử lại" ⇒ gửi lại thành công.

### 3.5 Idempotency — gửi lại không tạo bản trùng

**Thiết kế:**
- Bản ghi định danh bằng `uid` app sinh lúc tạo; push gửi **snapshot toàn bộ** + `rowVersion`.
- Server tìm theo `uid`: chưa có ⇒ thêm (gắn `user_id` hiện tại) · có, version gửi **lớn hơn** ⇒ cập nhật · còn lại ⇒ `IGNORED` (vẫn là thành công). Không cần bảng nhớ `requestId`.
- App xóa dòng Outbox bằng `deleteIfSent(id, versionĐãGửi)`: chỉ xóa khi `queued_version ≤` bản đã gửi ⇒ người dùng sửa tiếp trong lúc đang gửi thì dòng ở lại, lượt sau gửi bản mới.
- Cha và con gửi **cùng lô** (con trỏ cha bằng `uid`); cha chưa có ⇒ `RETRY` + `PARENT_MISSING`.

**Kiểm tra:** gửi cùng một lô 2 lần ⇒ lần 2 toàn `IGNORED`, không có bản ghi trùng.

### 3.6 Data Versioning — bản cũ không đè bản mới

**Thiết kế:**
- Bảng sửa được có `row_version` (bắt đầu 1, tăng theo luật D2, cùng transaction với Outbox). Bảng chỉ thêm (`feedback`, `xp_ledger`, `ai_usage_logs`, `game`) gửi `rowVersion = 1`.
- Server: version gửi lên **≤** bản đang lưu ⇒ không ghi (chạm theo D1).

**Giải pháp D4 — sửa bảng con thì tăng version bảng cha** (bảng con không có `row_version` riêng):
- Sửa `conversation_summary.summary` ⇒ tăng `conversations.row_version` + `enqueue(conversation)`.
- Sửa `quiz_answers.need_remember` ⇒ tăng `quiz_attempts.row_version` + `enqueue(attempt)`.
- Áp dụng bản pull ⇒ đặt `row_version` máy = `rowVersion` server.

**Kiểm tra:** push `rowVersion` cũ hơn bản đang lưu ⇒ `IGNORED`, dữ liệu server không đổi · sửa "cần nhớ" của 1 câu trả lời ⇒ có dòng Outbox `attempt`, máy khác nhận được.

### 3.7 Deletion Sync — xóa ở 1 máy, mọi nơi xóa theo

**Vấn đề cũ:** Room xóa thật; lúc push không dựng được snapshot thì app xóa luôn dòng Outbox ⇒ server không biết ⇒ máy khác còn, cài lại app thì bản ghi "sống lại".

**Giải pháp D5 — xóa đi qua Outbox (tombstone):**

*App:*
1. Hàm xóa ở Repository, **1 transaction**: đọc `row_version` ⇒ xóa dòng Room ⇒ `outboxDao.enqueue(entity, uid, row_version + 1)`.
2. Lúc push, `loadChange(uid) == null` ⇒ **không** xóa dòng Outbox, gửi:
   `{ "entity": "conversation", "uid": "4f1c…", "rowVersion": <queued_version>, "deleted": true, "data": {} }`
3. Pull nhận `deleted = true` ⇒ **luôn** xóa ở máy + xóa dòng Outbox (**xóa thắng sửa**).
4. Bản ghi con `deleted = true` mà chưa có cha ⇒ bỏ qua, không dừng loại đó.

*Server* (`ApplyAsync`, `deleted = true`, bỏ qua kiểm tra `data`):

| Trên server | Làm gì | Trả |
|---|---|---|
| Chưa có `uid` (bản nháp chưa từng backup) | Không tạo | `IGNORED` |
| Có, chưa xóa | `is_deleted = true`, `deleted_at = now()`, `row_version = max(đang lưu, gửi lên)`, **xóa mềm luôn bản ghi con** đồng bộ riêng (vd `messages` của `conversation`) | `APPLIED` |
| Đã xóa | — | `IGNORED` |

- Áp dụng cho **mọi** thao tác xóa (hội thoại kể cả bản nháp, game…): app luôn đi theo bước 1–2 ở trên, không xóa thẳng Room mà bỏ qua Outbox.
- Bản ghi đã `is_deleted` nhận bản **sửa** ⇒ `IGNORED` + chạm (D1) ⇒ máy gửi pull về và xóa theo.
- Admin xóa thông báo ⇒ xóa mềm qua `ExecuteForUserAsync`, không xóa cứng.

**Dọn dấu xóa — `SyncPurgeJob`** (server, Hangfire, mỗi ngày):
- Xóa thật các dòng `is_deleted = true AND deleted_at < now() - TOMBSTONE_DAYS` (**30 ngày**), kèm bảng con không có cột đồng bộ riêng (`conversation_summary`, `quizzes`, `questions`, `quiz_answers`).
- Đây là thao tác hệ thống, không phải dữ liệu mới của user ⇒ không cần `ExecuteForUserAsync`, không cấp `sync_seq`.
- `TOMBSTONE_DAYS = 30` là hằng số **giống nhau ở 2 bên** (`AppConstants` server + app).

**Máy không đồng bộ quá `TOMBSTONE_DAYS` — tải lại toàn bộ + đối chiếu** (app, bước 5 của `SyncWorker`):
- **Vấn đề:** dấu xóa đã bị dọn ⇒ máy offline lâu không bao giờ pull được `deleted = true` ⇒ bản ghi đã xóa ở máy khác vẫn còn trên máy này.
- **Điều kiện:** `last_sync_at` cũ hơn `TOMBSTONE_DAYS` (hoặc chưa có `last_sync_at` nhưng đã có `pull_cursor`).
- **Cách làm:** đưa mọi `pull_cursor` về `0` ⇒ pull đủ từng loại (áp dụng như 3.1) và gom các `uid` server trả về ⇒ pull xong **trọn** 1 loại thì xóa ở máy các bản ghi của loại đó **không có trong danh sách** và **không còn dòng Outbox** ⇒ lưu `last_sync_at` khi xong cả lượt.
- **Chỉ đối chiếu loại có thể bị xóa:** `conversation`, `message`, `game`, `attempt`, `notification`. Bỏ qua `profile`, `user_reward` và loại chỉ thêm (`xp`, `ai_usage`, `feedback`); riêng `ai_usage` server chỉ trả 2 ngày gần nhất nên đối chiếu sẽ xóa nhầm.
- Lượt bị ngắt giữa chừng ⇒ chưa lưu `last_sync_at` ⇒ lượt sau làm lại từ đầu, không sai.

**Kiểm tra:** xóa hội thoại ở A ⇒ server `is_deleted` cả hội thoại lẫn tin nhắn; B pull thì mất hội thoại; máy mới đăng nhập không thấy · đặt `deleted_at` lùi 31 ngày ⇒ job xóa thật dòng đó · máy C offline > 30 ngày còn hội thoại đã bị xóa ⇒ đồng bộ lại thì hội thoại mất trên C.

### 3.8 Security — chỉ chủ dữ liệu đọc / ghi

**Thiết kế:**
- `/api/v1/*` dùng JWT Supabase; policy `Student` (có `user_id`, `status = active`; bị khóa ⇒ 403 `ACCOUNT_LOCKED`).
- Mọi truy vấn lọc theo `CurrentUserId`; bản ghi / cha thuộc user khác ⇒ `REJECTED` + `FORBIDDEN`.
- App: Room mã hóa SQLCipher; session trong Keystore; gọi AI bằng `OkHttpClient` riêng, không gửi token Supabase cho nhà cung cấp AI.

**Giải pháp D7:**

| # | Việc | Ở đâu |
|---|---|---|
| a | **Bật RLS** cho mọi bảng schema `public`, **không tạo policy** ⇒ anon key trong APK không đọc / ghi bảng qua PostgREST. Server kết nối bằng owner nên không ảnh hưởng | Script `Scripts/04_security.sql` (không đổi bảng / cột) |
| b | **Quyền bucket Storage:** bucket **riêng tư `attachments`**; 3 policy SELECT / INSERT / UPDATE cho `authenticated` khi `(storage.foldername(name))[1] = auth.uid()::text` (UPDATE cho `upsert = true`); app upload đúng đường dẫn `<authUid>/<uid>.<đuôi>` | Cùng script `04` (đã chạy trên Supabase 22/11) |
| c | **Kiểm tra giới hạn** khi nhận push, sai ⇒ `REJECTED` + `VALIDATION_ERROR`: `score ≤ totalPoints` · `1 ≤ xpAmount ≤ max(max(xp.stage_reward), 5 × game.max_questions)` (XP PRACTICE = 5 × số câu đúng) · `createdAt ≤ now + 5 phút` · độ dài chuỗi, giới hạn cột `numeric` · trùng khóa UNIQUE (`requestId`, `uid` quiz / câu hỏi đã có) — kiểm trước, không để lỗi DB thành `RETRY` mãi. Chỉ chặn giá trị vô lý, **không** tính lại | `*SyncHandler` (server) |
| d | **Rate limit** theo user (claim `user_id`) **chỉ** cho `/api/v1/sync/*`: 60 request / phút (cửa sổ cố định) bằng `AddRateLimiter` ⇒ `429` (không body). `/config`, `/leaderboard`, `/me/fcm-token` không giới hạn. App coi `429` như mất mạng | `Helpers/RateLimitSetup.cs`, `Program.cs` · `SyncWorker` |
| e | **Khóa AI:** giới hạn theo package + SHA-1 của app, đặt hạn mức chi tiêu, đổi định kỳ ở trang Setting. Ẩn hẳn khóa cần proxy AI ⇒ ngoài phạm vi MVP | Cấu hình ngoài code |

**Kiểm tra:** gọi PostgREST bằng anon key ⇒ bị chặn · push `score > totalPoints` ⇒ `REJECTED` · 100 request / phút ⇒ `429`.

### 3.9 Sync Status — người dùng biết đang ở đâu

**Thiết kế — trạng thái từng bản ghi** (tra Outbox theo `entity` + `uid`, tra `request_state` với tin nhắn):

| Trạng thái | Hiển thị |
|---|---|
| Tin nhắn `RECEIVED` | Đồng hồ — "Sẽ gửi khi có mạng" |
| Tin nhắn `PROCESSING` | Xoay — AI đang trả lời |
| Outbox `PENDING` / `SYNCING` | Đồng hồ / xoay — "Chờ đồng bộ" |
| Không có dòng Outbox | Tích — "Đã đồng bộ" |
| Outbox `FAILED` | Cảnh báo + nút "Thử lại" |

**Giải pháp D8 — trạng thái cả lượt** (`GetSyncStatusUseCase` trả `Flow`):

| Thông tin | Lấy từ |
|---|---|
| Đang đồng bộ | `WorkInfo` của unique work `"sync"` = `RUNNING` |
| Số mục chờ / lỗi | Đếm Outbox `PENDING + SYNCING` / `FAILED` |
| Lần thành công cuối | `last_sync_at` |
| Lỗi lượt gần nhất (cả pull) | `last_sync_error` trong `SecureStorage` |

Home / Cài đặt hiện: *"Đang đồng bộ…"* · *"Chờ 3 · Lỗi 1"* · *"Lần cuối 10:25"* · lỗi gần nhất + nút "Đồng bộ ngay".
- **Đã làm (A4):** `ISyncRepository.observeStatus()` ghép `OutboxDao.observeCounts()` + `SyncScheduler.observeRunning()` (`WorkInfo` của unique work `sync`) + `last_sync_at` / `last_sync_error`; hiện ở dòng "Đồng bộ & ngoại tuyến" màn Cá nhân (Home chỉ có chuông thông báo).

**Kiểm tra:** mất mạng giữa lượt ⇒ Home hiện lỗi gần nhất và số mục chờ.

### 3.10 Performance — không gọi, không ghi thừa

**Thiết kế:**
- `GET /config` đầu mỗi lượt trả `latestSeq` (`MAX(sync_seq)` từng loại của user). App **bỏ qua** pull loại có `latestSeq ≤ pull_cursor` ⇒ lượt không có gì mới chỉ tốn 1 request.
- Push ≤ 100 mục / lô; pull ≤ 200 mục / trang, `hasMore = true` thì gọi tiếp với `after = nextAfter`.
- Outbox 1 dòng / bản ghi, nội dung đọc lúc gửi ⇒ sửa nhiều lần offline chỉ gửi 1 lần.

**Giải pháp D9:**
- **Nén gzip:** server bật `AddResponseCompression` (`EnableForHttps = true`); OkHttp tự giải nén, app không phải sửa.
- **Bỏ ghi trùng khi pull:** máy đã có `uid`, `rowVersion` bằng, **nội dung giống** bản máy, không còn dòng Outbox ⇒ bỏ qua, không `UPDATE` Room (bản app vừa push quay về). Bản bị chạm theo D1 cùng `rowVersion` nhưng **khác nội dung** ⇒ vẫn ghi đè.
  - So **sau khi chuẩn hóa** (`decodeNormalized`: đọc vào DTO rồi ghi lại bằng `AppJson`, bỏ field chỉ server trả, sắp danh sách con cố định) — server ghi đủ field null / mặc định nên so JSON thô luôn "khác".

**Kiểm tra:** đồng bộ khi không có gì mới ⇒ đúng 1 request (`GET /config`).
