# Web Admin UI — Prototype V7.1

Phạm vi: UI tĩnh, theo `AI_Study_Mentor_Web_Admin_Prototype_V7_1_Dashboard_Original.html` người dùng cung cấp.
Dashboard giữ bố cục gốc; các màn khác dùng các điều chỉnh V7.1.
Dữ liệu mẫu được đặt trực tiếp trong Razor View, chưa nối model/service/database.

## Thư mục

- `Server_Web_Ai_Study_Mentor/Views/Shared/_LayoutAdmin.cshtml`: layout dùng riêng cho preview.
- `Views/Shared/Partials/`: sidebar, header, footer, cảnh báo UI và phân trang mẫu.
- `Views/Login, Dashboard, User, AiUsage, Setting, Notification, Feedback, Report/`: Razor View từng màn.
- `wwwroot/css/admin-v71.css`: token, font, bố cục theo prototype, responsive.
- `wwwroot/js/admin-ui.js`: chỉ mở/đóng menu, dialog.
- `Controllers/Web/*Controller.cs`: GET trả View tĩnh. Không gọi service, repository, API hoặc database.

## Chạy xem UI

Từ thư mục `Server_Web_Ai_Study_Mentor`:

```powershell
dotnet run --project Server_Web_Ai_Study_Mentor.csproj --no-launch-profile --urls http://127.0.0.1:5187
```

Mở `http://127.0.0.1:5187/admin-preview/dashboard`.
Các đường dẫn bắt đầu bằng `/admin-preview/`; không thay route mặc định hoặc cấu hình auth.

| Đường dẫn | Giao diện |
|---|---|
| login | Đăng nhập, liên kết xem Dashboard mẫu độc lập với form |
| dashboard | Tổng quan gốc |
| users, users/details | Danh sách, chi tiết tài khoản mẫu |
| ai, ai/errors, ai/quota | Sử dụng/chi phí, log lỗi, hạn mức |
| settings | Cấu hình AI và giới hạn |
| notifications | Danh sách thông báo |
| notifications/create, notifications/edit, notifications/details | Tạo, sửa, xem thông báo mẫu |
| feedback, feedback/details | Danh sách, xử lý phản hồi mẫu |
| reports | Báo cáo và biểu đồ |

## Giới hạn có chủ đích

- Không thực hiện đăng nhập/2FA, phân quyền, khóa tài khoản, lưu cấu hình/phản hồi, gửi/hẹn giờ/xóa thông báo hoặc xuất file.
- Không tìm kiếm, lọc, sắp xếp hay phân trang dữ liệu; các điều khiển chỉ trình bày mẫu.
- Không lấy số liệu thật, không tính nghiệp vụ. Biểu đồ là SVG tĩnh từ prototype.
- Các nút nghiệp vụ được vô hiệu hóa hoặc chỉ mở hộp xác nhận minh họa; không thông báo thành công giả.
- Không sao chép mã Android, khung điện thoại/trình duyệt hay toàn bộ router prototype vào web.
- Font theo prototype dùng Google Fonts, có font hệ thống dự phòng.
- Preview chỉ chứa nội dung mẫu và các route GET công khai; chưa phải cổng quản trị có xác thực để dùng với dữ liệu thật.
