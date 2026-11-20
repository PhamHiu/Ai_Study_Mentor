# Quy chuẩn Font & Cỡ chữ — App AI Study Mentor

Áp dụng cho toàn bộ màn hình của app Android (Student).

## 1. Font chữ

| Vai trò | Font | Độ đậm | Dùng cho |
|---|---|---|---|
| Tiêu đề | **Lexend** | 700 – 800 | Tiêu đề đặc biệt, tiêu đề lớn, tiêu đề màn hình, tiêu đề nhỏ |
| Nội dung | **Be Vietnam Pro** | 400 (thường) · 600 (nhấn) · 700 (đậm) | Nội dung nổi bật, body, nội dung nhỏ, caption, chữ trong nút, chữ trong ô nhập |

> Font trong bảng lấy theo prototype `document/prototype/index.html`.

## 2. Cỡ chữ

| Thành phần | Kích thước | Độ đậm | Ví dụ |
|---|---|---|---|
| Nội dung phụ (Caption) | **12sp** | 400 / 700 | Thời gian tin nhắn, ngày tạo, ghi chú dưới biểu đồ, tag/badge, nhãn tab dưới |
| Nội dung nhỏ | **14sp** | 400 / 700 | Mô tả phụ trong thẻ, thông báo lỗi, nhãn ô nhập, chữ trong chip lọc, dòng phụ của item danh sách |
| Nội dung thông thường (Body) | **16sp** | 400 / 700 | Nội dung tin nhắn chat, câu hỏi/đáp án quiz, chữ trong ô nhập, nội dung chính của item danh sách, liên kết |
| Nội dung nổi bật | **18sp** | 700 | Chữ nút chính, tên item quan trọng (môn học, bài kiểm tra, phần thưởng), tiêu đề thẻ |
| Tiêu đề nhỏ | **20sp** | 700 | Tiêu đề mục trong màn (Thống kê tuần, Lịch sử), tiêu đề dialog/bottom sheet |
| Tiêu đề màn hình | **24sp** | 700 | Tiêu đề trên cùng của mỗi màn (Trang chủ, Hỏi AI, Tiến độ, Hồ sơ) |
| Tiêu đề lớn | **28sp** | 700 | Số liệu nổi bật: tổng XP, điểm bài kiểm tra, chuỗi ngày học |
| Tiêu đề đặc biệt | **32sp** | 700 | Tên app ở Splash, điểm số ở màn kết quả, lời chúc mừng lên cấp |

**Quy tắc:**

- Chỉ dùng 8 cỡ trên, không dùng cỡ lẻ (11.5, 12.5, 13, 15, 17sp…).
- Dùng đơn vị `sp`, để chữ to/nhỏ theo cài đặt cỡ chữ của máy.
- Khai báo cỡ chữ qua style/`textAppearance`, không ghi `textSize` thẳng trong layout.

> **Lưu ý:** Bảng trên là chuẩn mặc định. Trong một số trường hợp (chữ quá dài so với chỗ trống, màn hình nhỏ, thành phần đặc thù như biểu đồ, hoạt cảnh, ô OTP…) có thể chủ động điều chỉnh cỡ chữ hoặc độ đậm cho phù hợp, miễn là vẫn dễ đọc và hài hòa với các thành phần xung quanh.
