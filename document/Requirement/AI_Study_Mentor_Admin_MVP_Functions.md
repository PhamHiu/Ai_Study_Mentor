# DANH SÁCH CHỨC NĂNG ADMIN MVP — AI STUDY MENTOR

Phạm vi MVP gồm 5 nhóm chức năng quản trị cốt lõi, tập trung vào quản lý người dùng, giám sát AI, thông báo, phản hồi và báo cáo hệ thống.

## ADM01. Dashboard — Tổng quan hệ thống

| ID | Chức năng | Mô tả |
|---|---|---|
| ADM01.01 | User Statistics | Hiển thị tổng số người dùng đã đăng ký. |
| ADM01.02 | Active Users | Thống kê số người dùng đang hoạt động. |
| ADM01.03 | AI Usage Statistics | Hiển thị tổng số câu hỏi AI đã xử lý. |
| ADM01.04 | Usage Trends | Thống kê số lượt sử dụng theo ngày/tuần. |
| ADM01.05 | AI Service Status | Theo dõi tình trạng hoạt động của dịch vụ AI. |

## ADM02. User Management — Quản lý người dùng

| ID | Chức năng | Mô tả |
|---|---|---|
| ADM02.01 | View Users | Xem danh sách tài khoản người dùng. |
| ADM02.02 | Search Users | Tìm kiếm người dùng theo email hoặc ID. |
| ADM02.03 | View User Details | Xem thông tin cơ bản và trạng thái tài khoản. |
| ADM02.04 | Account Status Management | Khóa hoặc mở khóa tài khoản. |
| ADM02.05 | User Activity Statistics | Xem thống kê hoạt động của từng tài khoản. |

## ADM03. AI Usage Management — Quản lý sử dụng AI

| ID | Chức năng | Mô tả |
|---|---|---|
| ADM03.01 | AI Request Tracking | Theo dõi số lượt gọi AI. |
| ADM03.02 | AI API Cost Tracking | Theo dõi chi phí sử dụng API AI. |
| ADM03.03 | Usage Limit Management | Thiết lập giới hạn sử dụng AI (lưu ở bảng `app_settings`) và theo dõi mức sử dụng của từng tài khoản so với giới hạn. |
| ADM03.04 | AI Error Monitoring | Theo dõi lỗi khi AI xử lý câu hỏi. |
| ADM03.05 | AI Configuration | Cấu hình các tham số được phép thay đổi, như giới hạn câu hỏi hoặc model AI đang sử dụng (lưu ở bảng `app_settings`). |

## ADM04. Notification & User Feedback Management — Quản lý thông báo và phản hồi người dùng

### A. Notification Management — Quản lý thông báo

| ID | Chức năng | Mô tả |
|---|---|---|
| ADM04.01 | View Notifications | Xem danh sách thông báo đã tạo và gửi. |
| ADM04.02 | Manage Notifications | Tạo, chỉnh sửa và xóa thông báo. |
| ADM04.03 | Send Notifications | Gửi thông báo đến tất cả người dùng hoặc nhóm người dùng cụ thể. |
| ADM04.04 | Notification Status Management | Quản lý trạng thái thông báo: đã lên lịch, đã gửi. Chỉ sửa/xóa được thông báo đang ở trạng thái đã lên lịch. |
| ADM04.05 | Notification Delivery Statistics | Theo dõi số lượng người dùng nhận thông báo. |

### B. User Feedback Management — Quản lý phản hồi người dùng

| ID | Chức năng | Mô tả |
|---|---|---|
| ADM04.06 | View Feedback | Xem danh sách phản hồi do người dùng gửi. |
| ADM04.07 | Categorize Feedback | Phân loại phản hồi: góp ý, báo lỗi, đề xuất tính năng hoặc vấn đề liên quan đến AI. |
| ADM04.08 | View Feedback Details | Xem chi tiết nội dung phản hồi. |
| ADM04.09 | Feedback Status Management | Cập nhật trạng thái xử lý: chưa xử lý, đang xử lý, đã hoàn thành. |
| ADM04.10 | Feedback Processing Notes | Ghi chú kết quả xử lý phản hồi. |
| ADM04.11 | Feedback Statistics | Thống kê số lượng phản hồi theo loại và trạng thái. |

## ADM05. Reports & Analytics — Báo cáo và phân tích

| ID | Chức năng | Mô tả |
|---|---|---|
| ADM05.01 | New User Reports | Thống kê người dùng mới. |
| ADM05.02 | Subject Statistics | Thống kê các môn học được quan tâm. |
| ADM05.03 | Question Statistics | Thống kê số câu hỏi theo thời gian. |
| ADM05.04 | Feature Usage Analytics | Theo dõi mức độ sử dụng các chức năng. |
| ADM05.05 | Export Reports | Xuất báo cáo tổng hợp. |

---

**Tổng cộng: 5 nhóm chức năng MVP, gồm 31 chức năng chi tiết.**

Các nhóm quản lý lộ trình học tập, gói dịch vụ, phân quyền nâng cao, cấu hình hệ thống nâng cao và nhật ký quản trị được để ngoài phạm vi MVP nhằm giảm khối lượng phát triển ban đầu.
