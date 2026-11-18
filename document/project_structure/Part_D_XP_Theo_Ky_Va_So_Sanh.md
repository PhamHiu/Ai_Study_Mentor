# PHẦN D — XP THEO KỲ VÀ SO SÁNH TIẾN ĐỘ

Phạm vi: Home/Progress theo prototype m-home và m-progress, chỉ đọc dữ liệu Room.
Không cộng XP, sửa hồ sơ/bài làm, thêm bảng/cột/index, tăng version DB hay thêm dependency/API.

## 1. Hợp đồng số liệu

- XP là SUM(xp_ledger.xp_amount), cùng nguồn với tổng XP hiện tại; không lấy users.total_xp
  cache hoặc quiz_attempts.xp_earned dự kiến. Lọc created_at thuộc [from, until).
- Home hiển thị XP tuần theo thứ Hai 00:00 đến thứ Hai kế, giờ Việt Nam, ở XpStatusDto.weeklyXp.
  observeXpStatus đọc total/level/streak/weekly cùng transaction và tự tính lại khi qua ngày.
- Progress có totalXp theo Tuần/Tháng/Tất cả. Tất cả không có kỳ trước.
- Kỳ trước là toàn bộ kỳ lịch liền kề, không chồng nhau. Tháng dùng tháng lịch,
  có xử lý năm mới/tháng 28–29–30–31 ngày, không trừ cố định 30 ngày.
- Kỳ hiện tại vẫn đang diễn ra; UI và prompt ghi rõ so với cả kỳ lịch trước, không dự báo cả kỳ
  và không khẳng định hai khoảng đã có cùng số ngày hoạt động.
- Số câu hỏi vẫn đếm mọi câu user đã lưu, kể cả chờ/lỗi AI.
- Độ chính xác giữ D5: chỉ lượt DONE đầu tiên mỗi quiz trên toàn lịch sử rồi mới lọc kỳ,
  chỉ đáp án không rỗng. Lượt làm lại không trở thành lượt đầu khi đổi bộ lọc.

## 2. So sánh và trạng thái thiếu dữ liệu

- Số câu hỏi/XP: chênh lệch tuyệt đối, không phải phần trăm tăng trưởng.
- Độ chính xác: chênh lệch điểm phần trăm. Ví dụ 70% → 80% là tăng 10 điểm %, không phải 10%.
- Kỳ trước không có hoạt động đã lưu: hiện Chưa có dữ liệu kỳ trước, không xem là mốc 0 để báo tăng.
  Nếu kỳ trước có hoạt động nhưng riêng XP bằng 0 thì 0 là giá trị đo hợp lệ.
- Cần đáp án ở cả hai kỳ để so sánh độ chính xác; thiếu thì Chưa đủ đáp án để so sánh.
  Chênh lệch dương nhỏ hơn 0,1 điểm % dùng nhãn <0,1, tránh làm tròn thành tăng 0.
- Kỳ này chưa có hoạt động nhưng kỳ trước có: vẫn hiện số 0 và mức giảm thật.
  Không gọi AI chỉ dựa trên hoạt động kỳ trước; nút tạo nhận xét cần dữ liệu hiện tại.
- Nhánh tích hợp ba nhóm giữ schema 5: chỉ hiển thị thời gian làm lại quiz (D11).
  F31 đo thời gian đọc là thay đổi riêng; không suy ra thời gian đọc từ lượt quiz/XP.
- Cả hai kỳ rỗng: giữ trạng thái Empty. Chỉ có XP trong kỳ: vẫn có số liệu hợp lệ.

## 3. Cấu trúc

- GamificationDao.sumXpBetween: query đọc mới ở khối D, dùng mốc UTC.
- XpStatusDto.weeklyXp: số Home đọc qua IGamificationRepository/GetHomeSummaryUseCase đã có.
  Không đổi chữ ký addXp/settleAttemptXp của B/C.
- ProgressSummaryDto.totalXp + previousPeriod; ProgressBaselineDto chỉ chứa số tổng hợp kỳ trước.
- IProgressRepository.observePeriodSummary: implementation thật đọc hai kỳ cùng một transaction;
  observeSummary giữ tương thích caller cũ và không tự đoán kỳ cho khoảng tùy ý.
  Implementation cũ chưa hỗ trợ baseline được phép trả previousPeriod=null qua hàm mặc định.
- ProgressRepositoryImpl theo dõi thêm xp_ledger, đọc current/baseline nhất quán, xử lý trên IO.
- ProgressWindow.previous dùng cùng quy tắc kỳ cho GetProgressSummaryUseCase và GetInsightsUseCase.
- ProgressSummary tính delta và phân biệt hasCurrentActivity với Empty của UI.
- Home thêm pill XP tuần, giữ streak/kỷ lục. Progress có bốn ô đúng nhóm prototype:
  câu hỏi, độ chính xác, thời gian làm lại, XP kỳ; lượt hoàn tất chuyển thành dòng phụ.
  Nhãn tăng/giảm có mũi tên/số, màu theo resource sáng/tối hiện có.
- Nhận xét AI thêm XP/kỳ trước có hoạt động và giới hạn đo rõ ràng vào prompt tổng hợp.
  Không gửi nội dung tin nhắn/UID/email. Fingerprint bao gồm baseline, nên dữ liệu kỳ trước đổi
  cũng làm nhận xét cũ stale; không tự gọi AI khi Room cập nhật.

## 4. Kiểm thử

- PeriodComparisonTest: tuần Việt Nam, tháng/năm nhuận/năm mới, điểm phần trăm,
  tăng/giảm/thiếu baseline/thiếu đáp án, prior-only/XP-only và chọn đúng query hai kỳ.
- PeriodStatisticsRepositoryTest: SQL Room thật, biên [from, until), XP ledger thay vì cache,
  hai kỳ dùng cùng quy tắc lượt đầu, snapshot nguyên tử, Flow cập nhật khi cộng XP thật,
  chuyển sang thứ Hai không có lần ghi XP mới, từ chối khoảng sai.
- HomeSummaryIntegrationTest kiểm XP tuần sau ôn thật; test prompt kiểm số tổng hợp và fingerprint.
- Chạy cùng bộ hồi quy Progress, Home, XP và huy hiệu. Test dùng DB riêng;
  không chèn XP giả vào DB demo.
