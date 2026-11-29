# 12 — Kế hoạch chuyển việc gọi AI từ App sang Server (AI Proxy)

> Trạng thái: **ĐỀ XUẤT — chờ duyệt**. Tài liệu này đổi một nguyên tắc kiến trúc đã chốt
> ("Server không gọi AI", "chỉ 5 endpoint"). Khi được duyệt phải cập nhật `00`, `05` Mục 5, `06` Mục 4.1 / A6,
> `11` (hướng đồng bộ `ai_usage`) và `CLAUDE.md` gốc.

---

## 1. Hiện trạng (ngày 29/11/2026)

| Vị trí | Provider | Model | Base URL |
|---|---|---|---|
| Chính (chat, giải bài, sinh câu hỏi, insight…) | `deepseek` | `deepseek-v4.1-flash` | `https://api.vilao.ai/v1` |
| Dự phòng | `vilao` | `vgpt/gpt-6.1-sol` | `https://api.vilao.ai/v1` |
| Tạo ảnh | `vilao` | `bh5/gemini-3.1-flash-lite-image` | `https://api.vilao.ai/v1` |

Luồng hiện tại:

```
App ──GET /api/v1/config──► Server   (trả cả ai.*_base_url + ai.*_api_key)
App ──POST api.vilao.ai/v1/chat/completions──► Vilao   (app tự cầm khóa, tự fallback)
App ──POST /api/v1/sync/push (entity ai_usage)──► Server   (log do app tự khai)
```

Vấn đề:

1. **Lộ khóa**: khóa API xuống tới điện thoại (qua `/config`, và `BuildConfig` ở bản debug) ⇒ ai cầm APK/thiết bị cũng lấy được.
2. **Thông tin AI không chính xác**: `ai_usage_logs` (token, trạng thái, lỗi) do app tự khai; server tin luôn ⇒ chi phí
   `cost_usd` và thống kê có thể sai / bị sửa.
3. **Quota chỉ kiểm ở app** (`AiRepositoryImpl.checkQuota` đếm Room) ⇒ xóa dữ liệu app là vượt quota.
4. **Không quản lý tập trung**: Web Admin chưa có trang sửa `ai_models` / chọn model; đổi khóa phải sửa DB tay.

## 2. Mục tiêu và tiêu chí hoàn thành

| # | Tiêu chí | Cách kiểm |
|---|---|---|
| M1 | Không có khóa AI nào trong APK, trong `/config`, trong lưu lượng mạng của app | Quét chuỗi APK release; bắt gói (mitmproxy) chỉ thấy host server |
| M2 | App chỉ gọi server; mọi lệnh tới Vilao xuất phát từ server | Bắt gói: không có `api.vilao.ai` từ điện thoại |
| M3 | `ai_usage_logs` do server ghi (token thật từ gói `usage`, `cost_usd` theo giá `ai_models`, `model_id`) | Test tích hợp server |
| M4 | Quota + từ khóa cấm do server kiểm (nguồn sự thật) | Test: vượt quota ⇒ `429 QUOTA_EXCEEDED` |
| M5 | Fallback chính → dự phòng giữ nguyên hành vi (429 / 5xx / timeout / sai JSON, chặn 10 phút khi 429) | Test với HttpMessageHandler giả |
| M6 | Chat vẫn hiện chữ dần (streaming), độ trễ thêm ≤ ~300 ms | Đo thủ công trên emulator |
| M7 | Admin đổi model / base URL / khóa trên Web Admin, app dùng ngay không cần build lại | Thao tác thủ công |
| M8 | **Không đổi schema DB** (dùng bảng/cột đã có) | Không có migration mới |

## 3. Thiết kế mục tiêu

```
App ──POST /api/v1/ai/chat  (JWT, SSE stream)──► Server ──► Vilao (chính) ─lỗi─► Vilao (dự phòng)
App ──POST /api/v1/ai/image (JWT)──────────────► Server ──► Vilao images/generations
                                                   │
                                                   └─ ghi ai_usage_logs (sync_seq) ──GET /sync/pull──► Room
```

### 3.1. Endpoint mới (phá luật "5 endpoint" — cần duyệt)

**`POST /api/v1/ai/chat`**

```jsonc
// Request
{
  "feature": "chat",            // chat | image_extract | enhance | game | practice | insight (AppConstants.AiFeature)
  "systemPrompt": "...",        // Giai đoạn 1: app vẫn gửi prompt (giữ AiPrompts trên app)
  "userPrompt": "...",
  "attachment": { "mimeType": "image/jpeg", "base64": "..." },   // tùy chọn, giới hạn kích thước (vd 8 MB)
  "expectJson": true,
  "maxOutputTokens": 2048,
  "stream": true,
  "quotaGroupId": "uuid"        // tùy chọn: nhiều lô song song của 1 bộ câu hỏi chỉ tính 1 lượt (giống app hiện tại)
}
```

Phản hồi khi `stream=true` — `text/event-stream`:

```
event: delta   data: {"text":"..."}
event: done    data: {"text":"<toàn văn>","provider":"deepseek","model":"deepseek-v4.1-flash",
                      "inputTokens":120,"outputTokens":540,"usageUid":"<uid log>","quotaUsed":7,"quotaLimit":30}
event: error   data: {"code":"QUOTA_EXCEEDED|AI_UNAVAILABLE|BLOCKED_KEYWORD","message":"..."}
```

`stream=false` ⇒ trả `ApiResponse<AiChatResultDto>` như các endpoint hiện có.
Client **không được chọn model / base URL** — server tự lấy theo vị trí trong `app_settings`.

**`POST /api/v1/ai/image`** — `{ "prompt": "..." }` ⇒ `{ "mimeType": "image/png", "base64": "..." }`
(app lưu file như hiện nay). Timeout phía server 120 s.

> Phương án thay thế để giữ đúng số endpoint: gộp thành 1 `POST /api/v1/ai` có trường `kind`. Không khuyến nghị —
> phản hồi stream và ảnh khác nhau, gộp làm khó test.

### 3.2. Phía Server (tuân luật L1–L7)

| Thành phần | Việc |
|---|---|
| `Controllers/Api/AiApiController` | Nhận request, kiểm JWT (policy app), ghi SSE |
| `Services/Ai/AiProxyService` | Kiểm từ khóa cấm (`abuse.blocked_keywords`) → kiểm quota → chọn vị trí → gọi → fallback → ghi log |
| `Services/Ai/AiProviderHealth` | Chép logic chặn 10 phút khi 429 từ app (dùng `IMemoryCache`) |
| `Integrations/Ai/OpenAiCompatibleClient` | `AddHttpClient` typed; stream `chat/completions`, đọc gói `usage`; `images/generations` |
| `Repositories` | Dùng `ISettingRepository.GetAiModelsAsync` sẵn có; thêm hàm đếm `ai_usage_logs` hôm nay theo user + nhóm quota |
| Rate limit | Thêm policy `ai` (theo `user_id`) cạnh `AddSyncRateLimiter` |
| Log | Server tự `INSERT ai_usage_logs` với `uid` mới, `model_id`, `cost_usd = tokens × giá/1M`, `sync_seq` ⇒ app nhận qua `GET /sync/pull` |

Quota: nhóm "văn bản" (`chat`, `enhance`, `image_extract`, `insight`, `practice`) theo `quota.chat_per_day`,
nhóm `game` theo `quota.game_per_day` — giống `AiRepositoryImpl` hiện tại.

### 3.3. Phía App (tuân luật A1–A7)

| Thay đổi | Chi tiết |
|---|---|
| Thêm | `data/remote/api/AiApi` (+ DTO khớp tên field server) và client SSE (OkHttp) |
| Sửa | `AiGateway` thành lớp mỏng gọi server; `AiRepositoryImpl.executeAndLog` **không tự ghi** `ai_usage` nữa; `checkQuota` chỉ còn là gợi ý giao diện (đọc `quotaUsed/quotaLimit` từ `done`) |
| Xóa (giai đoạn dọn) | `DeepSeekProvider`, `OpenAiProvider`, `ImageGenClient` (phần gọi Vilao), `AiSlotConfig`, `ConfigKey.AI_*_API_KEY / _BASE_URL`, `BuildConfig` `DEEPSEEK_KEY_*`, `OPENAI_API_KEY`, `IMAGE_API_KEY`, `GEMINI_API_KEY`, hằng `DEFAULT_GEMINI_MODEL` |
| Giữ nguyên trên máy | `OnDeviceOcr`, `OnDeviceTranslator`, `PdfRasterizer`, `WikimediaPhotoClient`, `AiPrompts` (giai đoạn 1) |
| Đồng bộ | `AiUsageSyncHandler` chỉ còn **pull** (bảng Room `ai_usage_logs` giữ nguyên) |

### 3.4. `GET /config` và Web Admin

- `SettingService.GetConfigAsync` **ngừng trả** `ai.*_api_key` và `ai.*_base_url` (DTO đổi ở cả 2 bên).
- Trang Web Admin "Cấu hình AI": CRUD `ai_models` (provider, model, base_url, api_key, giá), chọn model cho
  3 vị trí (`app_settings`). Khóa **chỉ ghi, không hiển thị lại** (hiện dạng `sk-…abcd`).
- Khóa trong cột `ai_models.api_key` nên **mã hóa bằng ASP.NET Data Protection** (vẫn cột cũ, chỉ đổi nội dung ⇒ không đổi schema).

## 4. Lộ trình (mỗi giai đoạn: test trước, qua cổng mới sang bước sau)

| GĐ | Nhánh | Việc | Cổng |
|---|---|---|---|
| P0 | `docs/ai-proxy-plan` | Duyệt tài liệu này; cập nhật `00/05/06/11` + `CLAUDE.md` | Người dùng đồng ý |
| P1 | `feature/a-server-ai-proxy` | `OpenAiCompatibleClient` + `AiProxyService` (fallback, health, quota, từ cấm, ghi log) + `AiApiController` (SSE) | Test M3, M4, M5 xanh |
| P2 | `feature/a-server-ai-admin` | Trang Web Admin cấu hình AI + mã hóa khóa | M7 |
| P3 | `feature/a-app-ai-via-server` | App gọi server qua cờ `AI_VIA_SERVER` (debug bật, giữ đường cũ để so sánh) | Chat / game / ảnh chạy được, M6 |
| P4 | `feature/a-app-ai-cleanup` | Xóa đường gọi trực tiếp, khóa trong `BuildConfig` / `local.properties`, bỏ `_api_key` khỏi `/config` (cả 2 bên); server bỏ qua `ai_usage` do app cũ push | M1, M2 |
| P5 | — | **Thu hồi và cấp lại toàn bộ khóa Vilao** (khóa cũ đã từng nằm trên thiết bị / máy dev) | Khóa cũ trả 401 |

## 5. Rủi ro và cách xử lý

| Rủi ro | Xử lý |
|---|---|
| Server sập ⇒ mất toàn bộ AI | Chấp nhận (AI vốn cần mạng); app báo `AI_UNAVAILABLE` như hiện nay. Cân nhắc deploy server ổn định thay tunnel |
| Stream qua proxy / tunnel bị gom đệm | Tắt buffering (`Response.Body.FlushAsync` từng delta, header `X-Accel-Buffering: no`); test qua `chay_server_tunnel.ps1` |
| Server thành "proxy LLM miễn phí" vì app gửi prompt tự do | JWT bắt buộc + quota + rate limit + trần `maxOutputTokens` + không cho chọn model. Giai đoạn sau: đưa system prompt lên server (`promptKey`) |
| Độ trễ thêm 1 chặng | Server gần Vilao; dùng `HttpClient` giữ kết nối |
| App bản cũ vẫn gọi trực tiếp bằng khóa cũ | P5 thu hồi khóa ⇒ bản cũ hết dùng được AI; cần thông báo cập nhật |
| Tải băng thông ảnh đính kèm qua server | Giới hạn kích thước; app vẫn nén / raster trước khi gửi như hiện nay |

## 6. Quyết định cần người dùng chốt

1. Đồng ý **thêm 2 endpoint** `POST /api/v1/ai/chat` và `POST /api/v1/ai/image` (phá luật "5 endpoint")?
2. Giai đoạn 1 **giữ prompt trên app** (ít sửa) hay đưa prompt lên server ngay (an toàn hơn, sửa nhiều)?
3. Quota do **server quyết định** (khuyến nghị) và `ai_usage_logs` đổi hướng thành server → app?
4. Có mã hóa `ai_models.api_key` bằng Data Protection không?
