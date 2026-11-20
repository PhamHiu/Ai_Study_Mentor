# PHẦN D — THỜI GIAN ĐỌC LẠI CÂU TRẢ LỜI F31

## 1. Nghiệp vụ và phạm vi

Requirement F31 đo thời gian ôn câu trả lời. D11 trong thiết kế cũ đo làm lại quiz.
Hai chỉ số được giữ riêng, không chuyển lịch sử quiz/XP thành thời gian đọc.

- Chỉ đo câu trả lời AI không rỗng, không phải thông báo guard, đã tồn tại trước lúc mở màn.
- Áp dụng khi mở hội thoại cũ trong Chat và khi mở màn ôn câu trả lời từ Bookmark.
- Không tính preview của History/Bookmark, câu hỏi user, câu chờ/lỗi hoặc câu AI vừa sinh trong phiên mở hiện tại.
- Nội dung lời giải/khái niệm/lỗi thường gặp phải thực sự nhìn thấy trong viewport.
  Với nội dung dài, cần tối thiểu 48dp chiều cao nhìn thấy; nội dung ngắn cần thấy toàn chiều cao.
  Mỗi màn chỉ chọn một câu trả lời nhìn thấy; không nhân thời gian theo số thẻ.
- Chỉ đo khi lifecycle RESUMED, cửa sổ có focus, máy đang tương tác và không khóa.
  Mở modal, rời màn, chuyển ứng dụng hoặc tắt màn hình thì dừng/flush.
- Đây là thời gian nội dung nằm trong vùng đọc, không khẳng định người dùng đã hiểu bài.
  Không suy đoán tập trung bằng camera hay gửi nội dung đọc ra ngoài.

Không thay luật +2 XP ôn tập/ngày. Đọc đủ lâu không tự cộng XP.
Nút hoàn tất ôn tập và cơ chế REVIEW của nhóm XP giữ nguyên.

## 2. Cách đo và lưu

AnswerReviewTimer dùng elapsedRealtime để tính khoảng thời gian; wall clock chỉ gắn ngày UTC.
Sample định kỳ 1 giây và khi cuộn/focus/pause. Flush khoảng 5 giây hoặc khi ngắt/đổi câu trả lời.
Sai số quan sát thay đổi nội dung thường tối đa khoảng một chu kỳ sample.
Khoảng bị treo >2 giây hoặc đồng hồ hệ thống nhảy rõ rệt bị bỏ, không cộng thành nhiều phút đọc giả.

Mỗi checkpoint có UUID cố định, được xếp ghi trong scope ứng dụng, không phụ thuộc Fragment đã pop.
Room insert IGNORE theo UID giúp thử lại cùng checkpoint không cộng trùng.
Lỗi ghi báo cho người dùng, thử lại sau 5 giây. Kiểm tra chủ hồ sơ và nguồn trong transaction;
checkpoint của user cũ không được ghi sang tài khoản khác.
Nếu app bị kill đột ngột, phần chưa flush (thông thường dưới 5 giây) hoặc backlog chưa ghi có thể mất;
không khôi phục đồng hồ đang chạy từ timestamp cũ.

Không có FK tới message: thống kê đã ghi vẫn giữ khi xóa nguồn.
Nguồn bị xóa trước lần ghi checkpoint thì checkpoint đó bị bỏ.
clearAllTables theo luồng đăng xuất/đổi tài khoản của A vẫn dọn bảng mới.

## 3. Database và điểm phối hợp A/Hieu

17 bảng cũ không có chỗ lưu khoảng đọc F31. Bổ sung bảng **chỉ ở app**:
answer_review_intervals, Room version **5 → 6**, migration cộng thêm bảng/index.
Không đổi cột/ý nghĩa bảng B/C, không dùng app_settings để chứa dữ liệu người dùng.

| Cột | Kiểu | Ý nghĩa |
|---|---|---|
| local_id | Long PK tự tăng | Khóa cục bộ theo R4 |
| uid | String, unique | UUID checkpoint, cố định khi thử ghi lại |
| user_uid | String | Chủ dữ liệu |
| message_uid | String | UID câu trả lời nguồn, không lưu nội dung |
| started_at | Long | Đầu khoảng UTC, bao gồm |
| ended_at | Long | Cuối khoảng UTC, không bao gồm |

Chỉ mục (user_uid, started_at), unique(uid).
Dòng bất biến, không có cập nhật trạng thái/row_version.
MIGRATION_5_6 được đăng ký trong AppDatabase.create, giữ nguyên dữ liệu của 17 bảng cũ.
Schema 6 được export bằng KSP, schema 5 giữ để kiểm tra migration.
Fallback cũ cho các version khác chưa được thay bằng các migration lịch sử trong phạm vi này.

Theo xác nhận của Ngọc trong phiên bàn giao, Hieu đã duyệt migration F31 5→6 trước khi push.
PR tích hợp vẫn chờ Lead review/merge theo README Mục 4.1/5.4.
Chưa có hợp đồng server cho bảng này: không tạo entity Outbox/API giả, không sửa DB server,
không backup/khôi phục sang máy khác. Cần chốt hợp đồng đồng bộ riêng ở giai đoạn sau.

## 4. Kiến trúc và thống kê

- utils/AnswerReviewTimer: bộ đo thuần + phép hợp khoảng/chia ngày.
- AnswerReviewIntervalEntity, AnswerReviewDao, MIGRATION_5_6: lưu bền và truy vấn phần giao kỳ.
- IAnswerReviewRepository / AnswerReviewRepositoryImpl: lấy nguồn cũ, kiểm chủ/nguồn, ghi một lần, thử lại.
- OpenAnswerReviewUseCase / RecordAnswerReviewUseCase: điểm gọi cho ViewModel.
- AnswerReviewViewModel / AnswerReviewObserver: dùng chung cho ChatFragment và ConversationReviewFragment.
  Không gọi DAO/Repository từ UI hoặc thay nghiệp vụ ChatViewModel của B.
- ProgressRepositoryImpl đọc snapshot Room gồm bảng mới và user hiện tại.
  Các khoảng chồng nhau được hợp trước khi cộng; cắt đúng phần giao [from, until), chia ngày Việt Nam.
- ProgressSummaryDto.answerReviewTimeMillis và DailyActivityDto.answerReviewTimeMillis là F31.
  reviewTimeMillis cũ tiếp tục là thời gian làm lại quiz D11, tránh làm sai caller cũ.
- Progress giữ bố cục thẻ prototype: Thời gian ôn tập / Đọc lại câu trả lời,
  kèm dòng phụ Làm lại bài. Tuần/Tháng/Tất cả dùng cùng quy ước kỳ đang có.
- Prompt insight chỉ thêm số tổng hợp cùng nhãn đo rõ ràng; không gửi UID hay nội dung câu trả lời.
  Thay đổi số đọc khiến fingerprint cũ trở thành stale; không tự gọi AI để kiểm thử.

## 5. Kiểm thử

- AnswerReviewTimerTest: checkpoint, pause/focus/tắt màn, treo dài, đổi đồng hồ,
  đổi câu trả lời, khoảng chồng và mốc 00:00 Việt Nam.
- AnswerReviewRepositoryTest: nguồn cũ/hợp lệ, không cộng XP/Outbox, idempotence,
  giữ thống kê sau xóa nguồn, tài khoản khác, lọc kỳ, Flow tự cập nhật, lỗi rồi thử lại.
- AnswerReviewMigrationTest tạo DB SQLCipher version 5 riêng từ schema export;
  Room kiểm toàn bộ schema khi nâng lên 6, kiểm giữ XP/profile, bookmark/message và cấu hình.
- Chạy hồi quy Progress, History, XP, huy hiệu. Fixture chỉ trong test, không seed thời gian đọc giả.
- Cài APK bằng install -r -t, không gỡ/xóa dữ liệu app, không chạy connectedDebugAndroidTest.

## 6. Kết quả xác minh ngày 17/11/2026

- assembleDebug, toàn bộ testDebugUnitTest và assembleDebugAndroidTest: BUILD SUCCESSFUL.
- OPPO CPH2531: migration SQLCipher 5→6 OK (1 test); bộ F31 và hồi quy OK (96 tests).
  Bao gồm Progress, thống kê dạng câu, fixture mẫu, History, điểm giao Chat/XP, lõi XP,
  huy hiệu và ViewModel/giới hạn nhận xét AI. Dữ liệu test nằm trong DB riêng.
- Sửa fixture migration để xử lý schema JSON không có mảng indices ở bảng không có chỉ mục.
  Test cuối đạt; Room xác nhận toàn schema và dữ liệu v5 còn nguyên.
- App chính sau migration vẫn có Học sinh Demo, cấp 2, 117 XP và 7 hội thoại.
  Progress ban đầu đọc lại 0, làm lại bài 18 phút. Đọc hội thoại Tiếng Anh rồi trở về:
  F31 hiển thị 28 giây; làm lại bài 18 phút, độ chính xác 25% giữ nguyên.
- Đọc màn ôn Bookmark, đưa app ra nền, force-stop rồi mở lại:
  F31 vẫn giữ khoảng 1 phút; Tuần/Tháng/Tất cả hiển thị cùng lượng đọc của hôm nay.
  Home vẫn 117 XP; không bấm Hoàn tất ôn tập (+2 XP), không gửi câu hỏi/nhận xét AI.
- git diff --check đạt, không còn file unmerged; vẫn trên feature/d-data-contracts.
  Giữ chỉnh sửa tiêu đề Requirement của người dùng, không stage/commit/push/merge main.
- Bảng cục bộ mới và migration tuân thủ quy trình review theo README; xác nhận bàn giao hiện tại ở Mục 3.
