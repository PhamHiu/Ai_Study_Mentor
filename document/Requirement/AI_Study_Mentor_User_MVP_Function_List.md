# DANH SÁCH CHỨC NĂNG AI STUDY MENTOR

## Nhóm 1. Account & Profile — Tài khoản và hồ sơ

| ID  | Chức năng           | Mô tả                                                                                  |
| --- | ------------------- | -------------------------------------------------------------------------------------- |
| F01 | Register            | Đăng ký tài khoản bằng email.                                                          |
| F02 | Login               | Đăng nhập an toàn để truy cập lịch sử câu hỏi, câu trả lời đã lưu và thống kê học tập; hỗ trợ đăng xuất và quên mật khẩu. Đăng nhập bằng email/mật khẩu, Google hoặc Facebook (qua Supabase Auth). |
| F03 | Set education level | Chọn cấp học: THCS, THPT hoặc đại học.                                                 |
| F04 | Choose subjects     | Chọn các môn học quan tâm.                                                             |
| F05 | Explanation style   | Chọn phong cách giải thích: ngắn gọn, chi tiết hoặc từng bước.                         |
| F59 | Send feedback       | Gửi phản hồi, báo lỗi hoặc báo câu trả lời AI chưa đúng tới đội vận hành (Admin xử lý ở ADM04.06–ADM04.11). |

## Nhóm 2. AI Q&A — Hỏi đáp với AI

| ID  | Chức năng                | Mô tả                                         |
| --- | ------------------------ | --------------------------------------------- |
| F06 | Text question            | Gửi câu hỏi bằng văn bản.                     |
| F07 | Image upload             | Tải ảnh bài tập, phương trình hoặc sơ đồ lên. |
| F08 | Analyze question         | AI phân tích môn học và độ khó của câu hỏi.   |
| F09 | Generate answer          | AI tạo câu trả lời chính xác.                 |
| F10 | Step-by-step explanation | Giải thích từng bước khi phù hợp.             |
| F11 | Improve answer           | Cải thiện câu trả lời theo yêu cầu.           |
| F12 | Key concept summary      | Tóm tắt các khái niệm chính.                  |
| F13 | Common mistakes          | Chỉ ra các lỗi thường gặp.                    |
| F14 | Follow-up suggestions    | Đề xuất câu hỏi luyện tập tiếp theo.          |

## Nhóm 3. History & Library — Lịch sử và thư viện

| ID  | Chức năng                | Mô tả                                          |
| --- | ------------------------ | ---------------------------------------------- |
| F15 | Auto-save                | Tự động lưu tất cả câu hỏi và câu trả lời.     |
| F16 | View history             | Xem lịch sử câu hỏi.                           |
| F17 | Search history           | Tìm kiếm câu hỏi trước đây.                    |
| F18 | Bookmark                 | Đánh dấu câu trả lời quan trọng.               |
| F19 | Organize by subject      | Sắp xếp câu hỏi theo môn học.                  |
| F20 | Frequent topic detection | Nhận diện chủ đề thường gặp và đề xuất ôn tập. |

## Nhóm 4. AI Practice — Luyện tập với AI

| ID  | Chức năng         | Mô tả                              |
| --- | ----------------- | ---------------------------------- |
| F21 | Practice problems | Tạo bài tập luyện tập.             |
| F22 | Quiz              | Tạo bài kiểm tra.                  |
| F23 | Review exercises  | Tạo bài tập ôn tập.                |
| F24 | Multiple choice   | Hỗ trợ câu hỏi trắc nghiệm.        |
| F25 | Short answer      | Hỗ trợ câu hỏi trả lời ngắn.       |
| F26 | Fill-in-the-blank | Hỗ trợ câu hỏi điền vào chỗ trống. |
| F27 | Instant feedback  | Phản hồi kết quả ngay lập tức.     |

## Nhóm 5. Progress Tracking — Theo dõi tiến độ

| ID  | Chức năng            | Mô tả                                         |
| --- | -------------------- | --------------------------------------------- |
| F28 | Total questions      | Thống kê tổng số câu hỏi.                     |
| F29 | Subject statistics   | Thống kê các môn học được sử dụng nhiều nhất. |
| F30 | Quiz accuracy        | Thống kê độ chính xác khi làm bài kiểm tra.   |
| F31 | Review time          | Theo dõi thời gian ôn tập câu trả lời.        |
| F32 | AI progress insights | AI đưa ra nhận xét về tiến độ học tập.        |

## Nhóm 6. Gamification — Trò chơi hóa

| ID  | Chức năng        | Mô tả                                                                                   |
| --- | ---------------- | --------------------------------------------------------------------------------------- |
| F33 | XP               | Nhận điểm kinh nghiệm khi đặt câu hỏi, ôn tập câu trả lời hoặc hoàn thành bài kiểm tra. |
| F34 | Levels           | Hệ thống cấp độ.                                                                        |
| F35 | Avatars & themes | Mở khóa hình đại diện và giao diện.                                                     |
| F36 | Badges           | Nhận huy hiệu thành tích.                                                               |
| F37 | Leaderboard      | Bảng xếp hạng toàn cầu hoặc bạn bè.                                                     |

## Nhóm 7. Notifications — Thông báo

| ID  | Chức năng               | Mô tả                                                |
| --- | ----------------------- | ---------------------------------------------------- |
| F38 | Bookmark reminders      | Nhắc nhở ôn tập các câu trả lời đã đánh dấu.         |
| F39 | Repeated mistake alerts | Cảnh báo khi người dùng mắc lỗi lặp lại.             |
| F40 | Motivational messages   | Gửi thông điệp tạo động lực.                         |
| F41 | Daily/weekly summaries  | Tổng kết hoạt động học tập hằng ngày hoặc hằng tuần. |
| F60 | Notification inbox      | Xem danh sách thông báo đã nhận (từ hệ thống và Admin), đánh dấu đã đọc. |

## Nhóm 8. Security — Bảo mật

| ID  | Chức năng         | Mô tả                                                             |
| --- | ----------------- | ----------------------------------------------------------------- |
| F42 | Password strength | Kiểm tra độ mạnh của mật khẩu.                                    |
| F43 | Optional 2FA      | Hỗ trợ xác thực hai yếu tố tùy chọn.                              |
| F44 | Data protection   | Mã hóa và bảo vệ dữ liệu người dùng, lịch sử câu hỏi và hình ảnh. |
| F45 | Abuse detection   | Phát hiện hành vi spam hoặc nội dung không phù hợp.               |

## Nhóm 9. Offline & Sync — Ngoại tuyến và đồng bộ

| ID  | Chức năng      | Mô tả                                                    |
| --- | -------------- | -------------------------------------------------------- |
| F46 | Offline access | Xem các câu trả lời đã lưu khi không có Internet.        |
| F47 | Auto sync      | Đồng bộ câu hỏi mới khi kết nối Internet được khôi phục. |

## Nhóm 10. Monetization — Kiếm tiền (tùy chọn trong tương lai)

| ID  | Chức năng            | Mô tả                                                                                |
| --- | -------------------- | ------------------------------------------------------------------------------------ |
| F48 | Premium plan         | Gói Premium cung cấp số lượng câu hỏi AI không giới hạn và câu trả lời chi tiết hơn. |
| F49 | Priority response    | Ưu tiên tốc độ phản hồi AI nhanh hơn.                                                |
| F50 | Theme purchases      | Mua giao diện tùy chỉnh trong ứng dụng.                                              |
| F51 | Age-based ad control | Kiểm soát quảng cáo theo độ tuổi, tắt quảng cáo đối với người dùng nhỏ tuổi.         |

## Nhóm 11. AI Learning Path — Lộ trình học tập với AI(giải pháp mở rộng )

| ID  | Chức năng                    | Mô tả                                                        |
| --- | ---------------------------- | ------------------------------------------------------------ |
| F52 | Create learning path         | Người dùng tự tạo lộ trình học, nhập tên và chủ đề muốn học. |
| F53 | Set learning goals           | Đặt mục tiêu, trình độ hiện tại và thời hạn hoàn thành.      |
| F54 | AI learning path suggestion  | AI đề xuất các nội dung và thứ tự học dựa trên mục tiêu.     |
| F55 | Manage learning steps        | Thêm, sửa, xóa và sắp xếp các nội dung trong lộ trình.       |
| F56 | Track learning path progress | Đánh dấu nội dung đã hoàn thành và xem tiến độ tổng thể.     |
| F57 | AI learning path adjustment  | AI đề xuất điều chỉnh dựa trên kết quả và tiến độ học tập.   |
| F58 | Manage learning paths        | Xem danh sách, chỉnh sửa, tạm dừng hoặc xóa lộ trình đã tạo. |

### Ghi chú: Dữ liệu đề xuất để tạo lộ trình học tập

Các dữ liệu dưới đây là đề xuất bổ sung cho nhóm AI Learning Path, không thay đổi mô tả của các chức năng F52–F58.

**Dữ liệu người dùng nhập**

| Dữ liệu                   | Mức độ      | Mục đích                                                                 |
| ------------------------- | ----------- | ------------------------------------------------------------------------ |
| Chủ đề muốn học           | Bắt buộc    | Xác định nội dung cần xây dựng trong lộ trình.                           |
| Trình độ hiện tại         | Bắt buộc    | Chọn điểm bắt đầu phù hợp với năng lực người học.                        |
| Mục tiêu học tập          | Bắt buộc    | Xác định kết quả người dùng muốn đạt được.                               |
| Thời hạn hoàn thành       | Khuyến nghị | Phân bổ nội dung theo khoảng thời gian dự kiến.                          |
| Thời gian học mỗi ngày    | Bắt buộc    | Ước lượng khối lượng học phù hợp với lịch học.                           |
| Phương pháp học yêu thích | Tùy chọn    | Chọn cách học như lý thuyết, ví dụ, thực hành, dự án hoặc kết hợp.       |
| Kiến thức đã biết         | Tùy chọn    | Giúp AI nhận biết nội dung người dùng đã nắm vững và nội dung còn thiếu. |

**Dữ liệu AI có thể sử dụng trong quá trình học để điều chỉnh lộ trình**

| Dữ liệu                           | Mục đích                                    |
| --------------------------------- | ------------------------------------------- |
| Kết quả bài kiểm tra              | Đánh giá mức độ hiểu kiến thức.             |
| Các câu hỏi người dùng thường hỏi | Phát hiện chủ đề người dùng có thể còn yếu. |
| Bài tập sai và lỗi thường gặp     | Bổ sung nội dung cần ôn tập.                |
| Tiến độ hoàn thành                | Điều chỉnh thứ tự hoặc khối lượng học tập.  |
| Thời gian hoàn thành bài tập      | Ước lượng tốc độ học tập.                   |

**Cấu trúc lộ trình đề xuất:** Giai đoạn → Bài học → Bài thực hành → Tiêu chí hoàn thành.

---

**Tổng cộng: 60 chức năng, chia thành 11 nhóm.** (F59, F60 được bổ sung sau và đánh số tiếp để giữ nguyên mã các chức năng cũ.)
