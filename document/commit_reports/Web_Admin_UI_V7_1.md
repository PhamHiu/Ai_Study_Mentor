# PULL REQUEST REPORT – FEATURE

## 1. Thông tin chung

- **Tên nhánh:** `feature/d-web-admin-ui`.
- **Tên chức năng:** UI Web Admin theo Prototype V7.1.
- **Commit message:** `feat(admin-ui): xây dựng giao diện Web Admin theo prototype V7.1`.
- **Mô tả chức năng:** Dựng 15 trang Razor UI trong đúng project server và cấu trúc thư mục đã định nghĩa. Dashboard giữ bố cục gốc; các màn khác theo V7.1. Có layout, sidebar/header, bảng, form, biểu đồ SVG tĩnh và dữ liệu mẫu. Controller chỉ có GET mở View tại `/admin-preview/...`; JavaScript chỉ mở/đóng menu, dialog. Không triển khai đăng nhập/2FA, phân quyền, API, tính toán, lọc/phân trang, lưu, khóa tài khoản, gửi thông báo hoặc xuất báo cáo.
- **Nhánh gốc đã đồng bộ:** `origin/main` tại `b4ee545` trước khi commit.
- **Phạm vi:** Chỉ Web Admin UI; không sửa Android, Program.cs, service, repository, database hoặc cấu hình khóa.

## 2. Các thay đổi trong code

### 2.1. File được tạo mới (Create)

- `Server_Web_Ai_Study_Mentor/Views/Login/Index.cshtml`: Giao diện Login/Index.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/Dashboard/Index.cshtml`: Giao diện Dashboard/Index.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/User/Index.cshtml`: Giao diện User/Index.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/User/Details.cshtml`: Giao diện User/Details.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/AiUsage/Index.cshtml`: Giao diện AiUsage/Index.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/AiUsage/Errors.cshtml`: Giao diện AiUsage/Errors.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/Setting/Index.cshtml`: Giao diện Setting/Index.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/Notification/Index.cshtml`: Giao diện Notification/Index.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/Notification/Create.cshtml`: Giao diện Notification/Create.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/Feedback/Index.cshtml`: Giao diện Feedback/Index.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/Feedback/Details.cshtml`: Giao diện Feedback/Details.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/Report/Index.cshtml`: Giao diện Report/Index.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/Notification/Edit.cshtml`: Giao diện Notification/Edit.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/Notification/Details.cshtml`: Giao diện Notification/Details.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/AiUsage/Quota.cshtml`: Giao diện AiUsage/Quota.cshtml bằng Razor, dữ liệu mẫu tĩnh.
- `Server_Web_Ai_Study_Mentor/Views/Shared/Partials/_Sidebar.cshtml`: Khung Admin và thành phần UI dùng chung, điều hướng đúng route.
- `Server_Web_Ai_Study_Mentor/Views/Shared/Partials/_Header.cshtml`: Khung Admin và thành phần UI dùng chung, điều hướng đúng route.
- `Server_Web_Ai_Study_Mentor/Views/Shared/Partials/_Footer.cshtml`: Khung Admin và thành phần UI dùng chung, điều hướng đúng route.
- `Server_Web_Ai_Study_Mentor/Views/Shared/Partials/_AlertMessage.cshtml`: Khung Admin và thành phần UI dùng chung, điều hướng đúng route.
- `Server_Web_Ai_Study_Mentor/Views/Shared/Partials/_Pagination.cshtml`: Khung Admin và thành phần UI dùng chung, điều hướng đúng route.
- `Server_Web_Ai_Study_Mentor/Views/Shared/_LayoutAdmin.cshtml`: Khung Admin và thành phần UI dùng chung, điều hướng đúng route.
- `Server_Web_Ai_Study_Mentor/Controllers/Web/LoginController.cs`: Action GET chỉ trả View preview, không gọi service/database.
- `Server_Web_Ai_Study_Mentor/Controllers/Web/DashboardController.cs`: Action GET chỉ trả View preview, không gọi service/database.
- `Server_Web_Ai_Study_Mentor/Controllers/Web/UserController.cs`: Action GET chỉ trả View preview, không gọi service/database.
- `Server_Web_Ai_Study_Mentor/Controllers/Web/AiUsageController.cs`: Action GET chỉ trả View preview, không gọi service/database.
- `Server_Web_Ai_Study_Mentor/Controllers/Web/SettingController.cs`: Action GET chỉ trả View preview, không gọi service/database.
- `Server_Web_Ai_Study_Mentor/Controllers/Web/NotificationController.cs`: Action GET chỉ trả View preview, không gọi service/database.
- `Server_Web_Ai_Study_Mentor/Controllers/Web/FeedbackController.cs`: Action GET chỉ trả View preview, không gọi service/database.
- `Server_Web_Ai_Study_Mentor/Controllers/Web/ReportController.cs`: Action GET chỉ trả View preview, không gọi service/database.
- `Server_Web_Ai_Study_Mentor/wwwroot/css/admin-v71.css`: Màu, font, layout theo V7.1; giữ Dashboard gốc và màu nút đăng nhập.
- `Server_Web_Ai_Study_Mentor/wwwroot/js/admin-ui.js`: Chỉ mở/đóng menu và hộp thoại, không xử lý nghiệp vụ.
- `document/project_structure/Web_Admin_UI_V7_1.md`: Phạm vi UI, cấu trúc thư mục, đường dẫn và cách chạy preview.
- `document/commit_reports/Web_Admin_UI_V7_1.md`: Báo cáo bàn giao theo mẫu README mục 5.4.

### 2.2. File được chỉnh sửa (Modify)

Không có file đang được theo dõi bị chỉnh sửa trong commit UI này. Sửa link Lỗi AI và màu nút đăng nhập được bao gồm trong các file UI mới nêu trên.

### 2.3. File bị xóa (Delete)

Không.

## 3. Thay đổi Database

- **Có tác động đến Database:** Không.
- Không thêm/sửa/xóa bảng, cột, migration hoặc DTO dữ liệu thật.

## 4. Kiểm tra trước khi Push

- [x] Đã kiểm tra code và phạm vi thay đổi.
- [x] Đã kiểm tra các trang UI và liên kết.
- [x] Không có file xung đột.
- [x] Nhánh mới tạo từ main đã đồng bộ.
- [x] Đã kiểm tra build sau đồng bộ.
- [ ] Đã commit: sẽ xác nhận bằng commit thực tế trong PR.

Kết quả kiểm tra ngày 22/11/2026:
- `dotnet build Server_Web_Ai_Study_Mentor.csproj --no-restore`: thành công, 0 warning, 0 error.
- `gradlew.bat :app:assembleDebug`: thành công, theo checklist README; không đưa output build hoặc thay đổi Android vào commit.
- 15 trang UI, 13 link điều hướng và 2 asset CSS/JS: HTTP 200 sau pull main.
- Link Lỗi AI đã đúng `/admin-preview/ai/errors`.
- Đã xem ảnh desktop Dashboard/đăng nhập; nút đăng nhập có màu teal `#0D9488`, chữ trắng, vẫn disabled.
- CSS có responsive; chưa nghiệm thu đầy đủ mọi kích thước hoặc toàn bộ thao tác bằng bàn phím.
- Không chạy kiểm thử nghiệp vụ server hoặc kết nối dữ liệu thật trong phạm vi UI.

## 5. Xác nhận Push

- **Đã Merge trước khi Push:** Có — nhánh UI mới được tạo trực tiếp từ main đã cập nhật, không phát sinh merge commit dư.
- **Đã kiểm tra sau Merge:** Có — build và kiểm tra UI như trên.
- **Đã Push lên Remote:** Chưa tại thời điểm lập báo cáo; xác nhận trạng thái cuối trong Pull Request và kết quả push.

**Ghi chú:** Gộp toàn bộ UI vào một nhánh/PR. Không commit file Requirement người dùng đang sửa, thư mục .worktrees, ảnh kiểm tra, báo cáo cũ, khóa, bin/obj hoặc thư viện tải về. Không push/merge trực tiếp main. Preview chứa dữ liệu mẫu, chưa phải cổng Admin xác thực để dùng với dữ liệu thật.
