# PULL REQUEST REPORT – FEATURE

## 1. Thông tin chung

- **Tên nhánh:** `feature/b-web-admin-backend`.
- **Tên chức năng:** Nối backend thật cho Web Admin V7.1 (Dashboard, Danh mục model AI, Sử dụng & chi phí, Người dùng, Phản hồi, Báo cáo, Nhật ký kiểm toán).
- **Commit message:** `feat(admin): noi backend that cho web admin + cot moi va nhat ky kiem toan`.
- **Mô tả chức năng:** Trang Admin V7.1 trước đây chỉ là UI dữ liệu mẫu. PR này thay dữ liệu mẫu bằng truy vấn thật từ Supabase cho toàn bộ trang quản trị, thêm CRUD danh mục model AI (thêm/sửa/xóa, khóa API thật, đơn giá token và đơn giá ảnh), theo dõi chi phí theo từng API/khóa, bộ lọc + phân trang thật cho Người dùng và Phản hồi, biểu đồ/bảng theo giờ–ngày–tuần–tháng–năm, và một nhật ký kiểm toán chỉ-ghi-thêm cho mọi thao tác thêm/sửa/xóa của admin.
- **Nhánh gốc đã đồng bộ:** `origin/main` tại `93d702e` (đã gồm PR #73 cow-mascot). Nhánh này tạo từ cây đã là tổ tiên của `origin/main` nên diff PR chỉ gồm phần Web Admin backend.
- **Phạm vi:** Chỉ `Server_Web_Ai_Study_Mentor/**`. KHÔNG đụng Android (`App_Ai_Study_Mentor/**`), không đưa file công cụ (`.agents/`, `.agentsroom/`, `.mcp.json`, `*.cmd`), không đưa ảnh thử nghiệm chưa dùng.

## 2. Các thay đổi trong code

### 2.1. File được tạo mới (Create)

- `Controllers/Web/AiCatalogController.cs`: GET danh mục model + chi phí; POST thêm/sửa/xóa model và sửa giá (yêu cầu quyền admin), có ghi nhật ký kiểm toán.
- `Controllers/Web/AuditController.cs`: GET `/admin-preview/audit` – xem nhật ký kiểm toán, lọc theo thao tác, phân trang; chỉ đọc.
- `Helpers/AiBrand.cs`: Nhãn hiển thị gọn cho model (bỏ tiền tố cổng trung chuyển và tên nhà trung chuyển); KHÔNG đổi giá trị thật trong DB.
- `Models/AdminAiCatalog.cs`, `Models/DashboardVm.cs`, `Models/ReportVm.cs`, `Models/AdminUserModels.cs`, `Models/AdminFeedbackModels.cs`, `Models/AdminAuditList.cs`: ViewModel cho từng trang.
- `MentorDB/Entities/AuditLog.cs`: Entity bảng `audit_logs` (chỉ ghi thêm).
- `Views/Audit/Index.cshtml`: Bảng nhật ký kiểm toán (thời gian, admin, thao tác, chi tiết).
- `MentorDB/Migrations/20261129120817_AddModelPricePerRequest.*`: thêm cột `ai_models.price_per_request`.
- `MentorDB/Migrations/20261129121355_AddAuditLog.*`: thêm bảng `audit_logs`.
- `MentorDB/Migrations/20261129183000_AddUsageKeyRef.*`: thêm cột `ai_usage_logs.key_ref` + `quota_group`.

### 2.2. File được chỉnh sửa (Modify)

- `Controllers/Web/DashboardController.cs`: thay dữ liệu mẫu bằng truy vấn thật; mốc thời gian 7/14/30 ngày + theo năm hoạt động.
- `Controllers/Web/UserController.cs`, `FeedbackController.cs`: truy vấn thật, tìm kiếm, lọc trạng thái, phân trang; khóa/mở khóa người dùng và đổi trạng thái/ghi chú phản hồi (ghi nhật ký kiểm toán).
- `Controllers/Web/ReportController.cs`: số liệu tổng hợp thật (người dùng mới, câu hỏi, game, hoạt động), xu hướng và môn học quan tâm.
- `Controllers/Web/AiUsageController.cs`, `SettingController.cs`: chuyển sang dùng `AiCatalogController` logic/model thật.
- `Controllers/Web/AdminBaseController.cs`: thêm `AdminActor`, `Audit(...)` để ghi nhật ký kiểm toán cho các action POST.
- `MentorDB/Entities/AiModel.cs`: thêm thuộc tính `PricePerRequest`.
- `MentorDB/Entities/AiUsageLog.cs`: thêm `KeyRef`, `QuotaGroup`.
- `MentorDB/MentorDbContext.cs`: `DbSet<AuditLog>`, cấu hình cột mới.
- `Services/Sync/Handlers/AiUsageSyncHandler.cs`: chi phí lượt tạo ảnh tính theo `PricePerRequest` thay vì theo token.
- `Helpers/AppConstants.cs`: thêm hằng `AiFeature.ImageGeneration`.
- `Views/Dashboard|AiUsage|Setting|User|Feedback|Report/*.cshtml`, `Views/Shared/Partials/_Sidebar.cshtml`, `Views/_ViewImports.cshtml`, `wwwroot/css/admin-v71.css`: nối dữ liệu thật, thêm nút mốc thời gian, thẻ model, biểu đồ, bảng chi phí, link “Nhật ký kiểm toán”.
- `DTOs/Records/AiUsageLogDto.cs`, `Program.cs`: kèm `key_ref`/`quota_group`, đăng ký dịch vụ liên quan.

### 2.3. File bị xóa (Delete)

Không.

## 3. Thay đổi Database

- **Có tác động đến Database:** Có. 3 migration dưới đây đã được `dotnet ef database update` áp lên Supabase.

| Cột / Bảng mới | Kiểu | Thuộc | Tác dụng |
|---|---|---|---|
| `ai_usage_logs.key_ref` | varchar(16) | nhật ký gọi AI | Mã rút gọn của khóa API đã dùng cho lượt gọi đó ⇒ theo dõi request/chi phí **theo từng khóa API**, không chỉ theo model. |
| `ai_usage_logs.quota_group` | uuid (null) | nhật ký gọi AI | Gom nhiều lượt gọi vào **cùng một nhóm hạn mức (quota)** để tính và chặn theo nhóm. |
| `ai_models.price_per_request` | numeric (mặc định 0) | danh mục model | **Đơn giá USD mỗi lần gọi** cho API tạo ảnh — tính theo mỗi ảnh/mỗi request, không theo token. |
| `audit_logs` (bảng mới) | id, admin_id, actor, action, summary, created_at | nhật ký kiểm toán | **Lưu lịch sử mọi thao tác thêm/sửa/xóa của admin** (ai, lúc nào, làm gì). Chỉ ghi thêm (append-only); UI và API không cho sửa/xóa. |

- Cách tính chi phí: chat = (token_vào × giá_vào + token_ra × giá_ra) / 1.000.000; tạo ảnh = `price_per_request` mỗi lượt.
- Đơn giá token/ảnh của 3 model trong danh mục đã được đặt mặc định hợp lý (admin sửa được trong trang “Sử dụng & chi phí”). Khóa API thật giữ nguyên trong DB, chỉ hiển thị 4 ký tự cuối.

## 4. Kiểm tra trước khi Push

- [x] `dotnet build -c Debug`: thành công, 0 warning, 0 error.
- [x] 7 trang admin (`dashboard, reports, settings, ai, users, feedback, audit`) trả HTTP 200.
- [x] Các tham số mốc thời gian (hour/day/week/month/year, 7/14/30/year, 30/90/year) trả 200, không còn lỗi DateTime Kind.
- [x] 3 migration đã áp lên Supabase; truy vấn thật của từng trang chạy sạch.
- [x] Chỉ stage file trong `Server_Web_Ai_Study_Mentor/**`; không có file nhị phân, khóa, hay file công cụ trong commit.
- [ ] Đã push + mở PR: xác nhận trạng thái cuối trong Pull Request.

## 5. Xác nhận Push

- **Đã Merge trước khi Push:** Nhánh tạo từ cây đã là tổ tiên của `origin/main`; diff PR chỉ gồm phần Web Admin backend, không phát sinh merge commit dư.
- **Đã kiểm tra sau Merge:** Build + smoke-test như mục 4.
- **Đã Push lên Remote:** Xác nhận trong PR.

**Ghi chú:** Không commit thay đổi Android đang dở trong cây làm việc, không commit `.agents/ .agentsroom/ .mcp.json *.cmd` và ảnh chưa dùng. Trang preview `/admin-preview/...` xem được ẩn danh (dữ liệu mẫu); số liệu thật chỉ hiện sau khi đăng nhập quản trị. Không push/merge thẳng vào `main`.
