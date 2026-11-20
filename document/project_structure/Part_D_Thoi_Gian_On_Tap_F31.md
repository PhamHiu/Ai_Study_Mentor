# PHẦN D — THỜI GIAN ĐỌC LẠI CÂU TRẢ LỜI F31

## 1. Nghiệp vụ

F31 đo thời gian đọc lại câu trả lời AI. D11 đo thời gian làm lại quiz; giữ hai số liệu riêng.
Chỉ đo nội dung AI đã có trước lúc mở Chat/hội thoại ôn từ Bookmark, thực sự nằm trong viewport.
Nội dung dài cần thấy ít nhất 48dp, nội dung ngắn cần thấy toàn chiều cao.
Mỗi màn chọn một nội dung để không nhân thời gian khi có nhiều thẻ.

- Chỉ đo khi lifecycle RESUMED, có focus, máy đang tương tác và không khóa.
- Modal/trình xem ảnh-PDF, chạy nền, tắt màn hoặc rời nội dung thì dừng/flush.
- Không tính preview, câu hỏi user, câu chờ/lỗi/guard hoặc câu AI vừa tạo trong phiên mở hiện tại.
- Đây là thời gian hiển thị khi tương tác, không suy đoán người dùng đã hiểu bài.
- Đọc không tự cộng XP. Nút Hoàn tất ôn tập và luật REVIEW +2 XP giữ nguyên.

## 2. Bộ đo và checkpoint

AnswerReviewTimer dùng elapsedRealtime; wall clock chỉ xác định thời điểm UTC.
Sample mỗi giây, flush khoảng 5 giây và khi ngắt/đổi nội dung. Treo >2 giây hoặc đồng hồ nhảy thì bỏ khoảng đó.
Checkpoint có UUID cố định và được xếp ghi trên scope ứng dụng, không phụ thuộc Fragment còn tồn tại.
Ghi lỗi được báo và thử lại sau khoảng 5 giây, cùng UUID không cộng lại.
Kill đột ngột có thể mất phần chưa flush hoặc backlog chưa ghi; không cộng bù bằng thời gian chạy nền.

## 3. Lưu JSON trên app

Không còn AnswerReviewIntervalEntity, AnswerReviewDao hoặc bảng answer_review_intervals trong DB hiện tại.
ProgressJsonStore dùng:
- noBackupFilesDir/progress_json/<SHA-256 owner>/review-YYYY-MM-DD.json.
- Envelope version 1, ownerUid, day và danh sách checkpoint uid/messageUid/startedAt/endedAt.
- Ngày đặt tên theo giờ Việt Nam của startedAt. Khoảng cắt ngang 00:00 vẫn được chia khi thống kê.
- Tên thư mục owner được hash; không dùng UID làm đường dẫn tùy ý.
- AtomicFile ghi nguyên tử; lock dùng chung theo đường dẫn giữa các instance.
- Chỉ phát changes sau khi ghi thành công, UID trùng giữ checkpoint đầu tiên.
- File hỏng/không đúng owner/format gây lỗi đọc, không giả thành danh sách rỗng và không ghi đè lịch sử hỏng.
- Mỗi file giới hạn 8 MiB. Dữ liệu nằm trong vùng riêng của app, không thuộc SQLCipher và không vào backup hệ thống.

AnswerReviewRepositoryImpl vẫn kiểm profile/source trong Room transaction trước khi ghi:
AI không rỗng, không guard, tồn tại trước thời điểm đo và owner vẫn là người đang có hồ sơ.
Nguồn bị xóa trước ghi thì bỏ checkpoint; nguồn bị xóa sau ghi không xóa thời gian đã đọc.
Khi chuyển tài khoản, SyncRepositoryImpl dọn file owner cũ cùng luồng dọn Room.
Gỡ app/xóa dữ liệu app cũng xóa JSON. Chưa có API/server hoặc Outbox đồng bộ dữ liệu đọc.

## 4. Nâng cấp bản thử cũ

AppDatabase version 8 chỉ giữ 17 bảng chung, không tạo hai bảng F31/F32 riêng.
- v5 → v8: giữ nguyên bảng/dữ liệu, không đi qua bước tạo bảng riêng.
- v6/v7 → v8: xuất checkpoint và cache cũ sang JSON, sau đó DROP hai bảng riêng.
- Ghi JSON lỗi làm migration thất bại và rollback DB; vẫn có thể mở lại để thử chuyển.
- File đã xuất trước lỗi không bị cộng trùng khi thử lại nhờ UID cố định; cache mới hơn không bị ghi đè.
- Schema 5/6/7 chỉ giữ làm fixture test; schema 8 mô tả DB hiện tại.

## 5. Đọc tiến độ

ProgressRepositoryImpl kết hợp snapshot Room và changes của file JSON.
Hợp các khoảng chồng, cắt phần giao [from, until), chia đúng ngày Việt Nam.
answerReviewTimeMillis là thời gian đọc F31; reviewTimeMillis vẫn là làm lại quiz D11.
Tuần/Tháng/Tất cả và kỳ trước sử dụng cùng nguồn; không seed thời gian đọc giả.
Chỉ số tổng hợp đi vào nhận xét AI; không gửi UID hoặc nội dung file đọc vào prompt.

## 6. Kiểm thử

- AnswerReviewTimerTest: focus/pause, treo, đổi đồng hồ, checkpoint, ngày Việt Nam.
- AnswerReviewRepositoryTest: nguồn/owner, chống trùng, hợp khoảng, giới hạn kỳ, Flow và lỗi ghi/thử lại.
- ProgressJsonStoreTest: ghi đồng thời qua nhiều instance, AtomicFile rollback, tách owner/path,
  khôi phục file qua instance mới, file hỏng/format sai, khoảng cắt 00:00.
- AnswerReviewMigrationTest: SQLCipher v5 → v8 giữ XP/bookmark/config và không tạo hai bảng riêng.
- ProgressInsightMigrationTest: SQLCipher v6/v7 xuất JSON, rollback khi lỗi giữa chừng và thử lại không cộng trùng.
- Test dùng DB/thư mục riêng và cài bản com.aistudymentor.f35check bằng install -r -t;
  không clear/gỡ app chính hoặc chạy LiveTest AI thật.
- Kết quả bàn giao: [Part_D_JSON_Storage.md](../commit_reports/Part_D_JSON_Storage.md).
